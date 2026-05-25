#!/usr/bin/env python
# ============================================================================
# KrishiMitra - Plant Disease Classification using EfficientNet-B3
# ============================================================================
# Dataset: https://www.kaggle.com/datasets/harshdsgdfsg/complete-plant-disease
# Hardware: Kaggle GPU (T4/P100 - 16GB VRAM)
# Framework: TensorFlow / Keras
# ============================================================================

# %% [markdown]
# # 🌿 Plant Disease Classification with EfficientNet-B3
# **Goal**: Build a high-accuracy CNN model to classify 38 plant disease categories
# using transfer learning with EfficientNet-B3 and mixed-precision training.

# %% --- CELL 1: Setup & Imports ---
import os
import gc
import numpy as np
import pandas as pd
import matplotlib.pyplot as plt
import seaborn as sns
from pathlib import Path
import warnings
warnings.filterwarnings('ignore')

import tensorflow as tf
from tensorflow import keras
from tensorflow.keras import layers, callbacks, optimizers
from tensorflow.keras.applications import EfficientNetB3
from tensorflow.keras import mixed_precision
from sklearn.metrics import classification_report, confusion_matrix
from sklearn.utils.class_weight import compute_class_weight

# Clear any leftover session from previous runs
tf.keras.backend.clear_session()
gc.collect()

print(f"TensorFlow version: {tf.__version__}")
print(f"GPUs available: {tf.config.list_physical_devices('GPU')}")

# Enable memory growth to avoid OOM
gpus = tf.config.list_physical_devices('GPU')
if gpus:
    for gpu in gpus:
        tf.config.experimental.set_memory_growth(gpu, True)
    print(f"GPU memory growth enabled for {len(gpus)} GPU(s)")

# Enable mixed precision for faster training + lower memory
policy = mixed_precision.Policy('mixed_float16')
mixed_precision.set_global_policy(policy)
print(f"Mixed precision policy: {policy.name}")

# %% --- CELL 2: Configuration ---
class Config:
    DATASET_DIR = '/kaggle/input/complete-plant-disease'
    IMG_SIZE = 224          # Reduced from 300 to fit Kaggle GPU memory
    BATCH_SIZE = 8          # Safe for 16GB GPU with 157K+ images
    EPOCHS_PHASE1 = 10      # Feature extraction phase
    EPOCHS_PHASE2 = 15      # Fine-tuning phase
    LEARNING_RATE_P1 = 1e-3
    LEARNING_RATE_P2 = 1e-5
    SEED = 42
    VAL_SPLIT = 0.2
    DROPOUT = 0.4
    LABEL_SMOOTHING = 0.1
    NUM_WORKERS = 2
    PREFETCH = tf.data.AUTOTUNE

cfg = Config()
tf.random.set_seed(cfg.SEED)
np.random.seed(cfg.SEED)

# %% --- CELL 3: Discover Dataset Structure & Flatten Hierarchy ---
base = Path(cfg.DATASET_DIR)

# Find the actual dataset root (may be nested inside a subfolder like "Dataset")
dataset_root = base
for child in sorted(base.iterdir()):
    if child.is_dir():
        # Check if this child has sub-subdirectories (Crop/Disease pattern)
        grandchildren = [gc for gc in child.iterdir() if gc.is_dir()]
        if grandchildren:
            # Check if grandchildren also have subdirs (meaning child is a wrapper)
            has_deeper = any(
                any(ggc.is_dir() for ggc in gc.iterdir()) for gc in grandchildren
            )
            if has_deeper:
                dataset_root = child
                break

print("Dataset root:", dataset_root)
print("\nTop-level crop folders:")
crop_folders = sorted([p for p in dataset_root.iterdir() if p.is_dir()])
for p in crop_folders:
    disease_dirs = sorted([d for d in p.iterdir() if d.is_dir()])
    print(f"  [CROP] {p.name} → {len(disease_dirs)} disease classes")
    for d in disease_dirs:
        img_count = len([f for f in d.iterdir()
                         if f.suffix.lower() in ('.jpg','.jpeg','.png','.bmp')])
        print(f"         ├── {d.name}: {img_count} images")

# ---------- Flatten into Crop___Disease symlinked structure ----------
# Keras image_dataset_from_directory needs a single-level class folder layout.
# Our dataset is Crop/Disease/images (two levels), so we create symlinks:
#   /kaggle/working/flat_dataset/Crop___Disease → original disease folder

FLAT_DIR = '/kaggle/working/flat_dataset'
flat_path = Path(FLAT_DIR)
import shutil
if flat_path.exists():
    shutil.rmtree(flat_path)
os.makedirs(flat_path, exist_ok=True)

total_classes = 0
total_images = 0
for crop_dir in crop_folders:
    for disease_dir in sorted(crop_dir.iterdir()):
        if not disease_dir.is_dir():
            continue
        # Create a clean class name: "Apple___Apple_scab"
        class_name = f"{crop_dir.name}___{disease_dir.name}"
        link_path = flat_path / class_name
        os.symlink(str(disease_dir), str(link_path))
        img_count = len([f for f in disease_dir.iterdir()
                         if f.suffix.lower() in ('.jpg','.jpeg','.png','.bmp')])
        total_classes += 1
        total_images += img_count

print(f"\n✅ Flattened dataset created at: {FLAT_DIR}")
print(f"   Total classes: {total_classes}")
print(f"   Total images : {total_images}")

train_dir = FLAT_DIR
val_dir = None  # Will split from training data

# List all classes
class_names = sorted([d for d in os.listdir(train_dir)
                      if os.path.isdir(os.path.join(train_dir, d))])
NUM_CLASSES = len(class_names)
print(f"\nClass listing ({NUM_CLASSES} classes):")
for i, name in enumerate(class_names):
    count = len([f for f in os.listdir(os.path.join(train_dir, name))
                 if f.lower().endswith(('.jpg','.jpeg','.png','.bmp'))])
    print(f"  {i:2d}. {name}: {count} images")

# %% --- CELL 4: Dataset Analysis & Visualization ---
# Count images per class
class_counts = {}
for cls in class_names:
    cls_path = os.path.join(train_dir, cls)
    class_counts[cls] = len([f for f in os.listdir(cls_path)
                             if f.lower().endswith(('.jpg','.jpeg','.png','.bmp'))])

counts_df = pd.DataFrame({
    'Class': list(class_counts.keys()),
    'Count': list(class_counts.values())
}).sort_values('Count', ascending=True)

fig, ax = plt.subplots(figsize=(12, 10))
colors = plt.cm.viridis(np.linspace(0.2, 0.9, len(counts_df)))
ax.barh(counts_df['Class'], counts_df['Count'], color=colors)
ax.set_xlabel('Number of Images', fontsize=12)
ax.set_title('Class Distribution in Training Set', fontsize=14, fontweight='bold')
plt.tight_layout()
plt.savefig('class_distribution.png', dpi=100)
plt.show()

total_images = sum(class_counts.values())
print(f"\nTotal training images: {total_images}")
print(f"Min class size: {min(class_counts.values())}")
print(f"Max class size: {max(class_counts.values())}")
print(f"Mean class size: {np.mean(list(class_counts.values())):.0f}")
print(f"Imbalance ratio: {max(class_counts.values())/max(1,min(class_counts.values())):.2f}")

# --- Oversample minority classes to reduce imbalance ---
# Classes with very few images (<MIN_SAMPLES) get copies to reach MIN_SAMPLES.
# This is OFFLINE oversampling — actual augmentation happens later in the pipeline.
MIN_SAMPLES = 200

# Since train_dir uses symlinks to the read-only input, we need to convert
# symlinked classes that need oversampling into real directories with copies.
minority_classes = {cls: cnt for cls, cnt in class_counts.items() if cnt < MIN_SAMPLES}
print(f"\n⚠️  {len(minority_classes)} classes have < {MIN_SAMPLES} images — oversampling...")

for cls, count in minority_classes.items():
    cls_dir = Path(train_dir) / cls
    # Read all original image paths (following symlink)
    orig_files = [cls_dir / f for f in os.listdir(cls_dir)
                  if f.lower().endswith(('.jpg','.jpeg','.png','.bmp'))]
    if not orig_files:
        continue

    # Replace symlink with a real directory containing copies
    real_target = cls_dir.resolve()
    os.unlink(cls_dir)           # remove symlink
    os.makedirs(cls_dir)         # create real dir

    # Copy original files
    for f in real_target.iterdir():
        if f.suffix.lower() in ('.jpg','.jpeg','.png','.bmp'):
            shutil.copy2(str(f), str(cls_dir / f.name))

    # Duplicate until we reach MIN_SAMPLES
    existing = [f for f in cls_dir.iterdir()]
    copies_needed = MIN_SAMPLES - len(existing)
    for i in range(copies_needed):
        src = existing[i % len(existing)]
        dst = cls_dir / f"oversample_{i}_{src.name}"
        shutil.copy2(str(src), str(dst))

    new_count = len(list(cls_dir.iterdir()))
    print(f"  {cls}: {count} → {new_count}")

# Recount after oversampling
for cls in class_names:
    cls_path = os.path.join(train_dir, cls)
    class_counts[cls] = len([f for f in os.listdir(cls_path)
                             if f.lower().endswith(('.jpg','.jpeg','.png','.bmp'))])

total_images_new = sum(class_counts.values())
new_ratio = max(class_counts.values()) / max(1, min(class_counts.values()))
print(f"\n✅ After oversampling:")
print(f"   Total images : {total_images} → {total_images_new}")
print(f"   Min class    : {min(class_counts.values())}")
print(f"   Imbalance    : 556.52 → {new_ratio:.2f}")

# %% --- CELL 5: Sample Image Visualization ---
fig, axes = plt.subplots(4, 5, figsize=(16, 13))
fig.suptitle('Sample Images from Each Category', fontsize=16, fontweight='bold')
sample_classes = class_names[:20]  # Show first 20

for idx, (ax, cls) in enumerate(zip(axes.flat, sample_classes)):
    cls_path = os.path.join(train_dir, cls)
    img_files = [f for f in os.listdir(cls_path) if f.lower().endswith(('.jpg','.jpeg','.png'))]
    if img_files:
        img = tf.keras.utils.load_img(
            os.path.join(cls_path, img_files[0]),
            target_size=(cfg.IMG_SIZE, cfg.IMG_SIZE)
        )
        ax.imshow(img)
    short_name = cls.replace('___', '\n').replace('_', ' ')
    ax.set_title(short_name, fontsize=7, fontweight='bold')
    ax.axis('off')
plt.tight_layout()
plt.savefig('sample_images.png', dpi=100)
plt.show()

# Check image properties
sample_path = os.path.join(train_dir, class_names[0])
sample_file = [f for f in os.listdir(sample_path) if f.lower().endswith(('.jpg','.jpeg','.png'))][0]
sample_img = tf.keras.utils.load_img(os.path.join(sample_path, sample_file))
sample_arr = tf.keras.utils.img_to_array(sample_img)
print(f"\nSample image shape: {sample_arr.shape}")
print(f"Pixel value range: [{sample_arr.min()}, {sample_arr.max()}]")
print(f"Data type: {sample_arr.dtype}")

# %% --- CELL 6: Data Pipeline ---
# Augmentation layers (GPU-accelerated)
data_augmentation = keras.Sequential([
    layers.RandomFlip("horizontal_and_vertical"),
    layers.RandomRotation(0.3),
    layers.RandomZoom((-0.15, 0.15)),
    layers.RandomContrast(0.2),
    layers.RandomBrightness(0.1),
    layers.RandomTranslation(0.1, 0.1),
], name="data_augmentation")

def load_datasets():
    """Load train and validation datasets."""
    if val_dir is not None:
        # Pre-split dataset
        train_ds = tf.keras.utils.image_dataset_from_directory(
            train_dir,
            image_size=(cfg.IMG_SIZE, cfg.IMG_SIZE),
            batch_size=cfg.BATCH_SIZE,
            label_mode='categorical',
            shuffle=True,
            seed=cfg.SEED,
        )
        val_ds = tf.keras.utils.image_dataset_from_directory(
            val_dir,
            image_size=(cfg.IMG_SIZE, cfg.IMG_SIZE),
            batch_size=cfg.BATCH_SIZE,
            label_mode='categorical',
            shuffle=False,
            seed=cfg.SEED,
        )
    else:
        # Create split from single directory
        train_ds = tf.keras.utils.image_dataset_from_directory(
            train_dir,
            image_size=(cfg.IMG_SIZE, cfg.IMG_SIZE),
            batch_size=cfg.BATCH_SIZE,
            label_mode='categorical',
            validation_split=cfg.VAL_SPLIT,
            subset='training',
            shuffle=True,
            seed=cfg.SEED,
        )
        val_ds = tf.keras.utils.image_dataset_from_directory(
            train_dir,
            image_size=(cfg.IMG_SIZE, cfg.IMG_SIZE),
            batch_size=cfg.BATCH_SIZE,
            label_mode='categorical',
            validation_split=cfg.VAL_SPLIT,
            subset='validation',
            shuffle=False,
            seed=cfg.SEED,
        )
    return train_ds, val_ds

train_ds, val_ds = load_datasets()

# Optimize pipeline for GPU
# NOTE: .cache() removed — dataset is too large (~157K images) to fit in RAM.
# OS-level file caching + .prefetch() keeps the GPU fed efficiently.
def prepare_dataset(ds, augment=False):
    if augment:
        ds = ds.map(lambda x, y: (data_augmentation(x, training=True), y),
                    num_parallel_calls=cfg.PREFETCH)
    ds = ds.prefetch(cfg.PREFETCH)
    return ds

train_ds = prepare_dataset(train_ds, augment=True)
val_ds = prepare_dataset(val_ds, augment=False)

print(f"Train batches: {tf.data.experimental.cardinality(train_ds).numpy()}")
print(f"Val batches  : {tf.data.experimental.cardinality(val_ds).numpy()}")

# %% --- CELL 7: Compute Class Weights ---
# Compute directly from class_counts (already available from Cell 4).
# Formula: weight_i = total_samples / (n_classes * count_i)  — same as sklearn 'balanced'
total_samples = sum(class_counts.values())
n_classes = len(class_names)
class_weight_dict = {}
for i, cls in enumerate(class_names):
    class_weight_dict[i] = total_samples / (n_classes * class_counts[cls])

print(f"Class weights computed for {len(class_weight_dict)} classes")
print(f"Weight range: [{min(class_weight_dict.values()):.3f}, {max(class_weight_dict.values()):.3f}]")

# %% --- CELL 8: Build EfficientNet-B3 Model ---
def build_model(num_classes, trainable_base=False):
    """Build EfficientNet-B3 with custom classification head."""
    # Input layer
    inputs = layers.Input(shape=(cfg.IMG_SIZE, cfg.IMG_SIZE, 3), name='input_image')

    # EfficientNet-B3 backbone (ImageNet pretrained)
    base_model = EfficientNetB3(
        include_top=False,
        weights='imagenet',
        input_tensor=inputs,
    )
    base_model.trainable = trainable_base

    # Custom classification head
    x = base_model.output
    x = layers.GlobalAveragePooling2D(name='global_avg_pool')(x)
    x = layers.BatchNormalization(name='bn_head')(x)
    x = layers.Dense(512, activation='relu', name='dense_512')(x)
    x = layers.Dropout(cfg.DROPOUT, name='dropout_1')(x)
    x = layers.Dense(256, activation='relu', name='dense_256')(x)
    x = layers.Dropout(cfg.DROPOUT * 0.5, name='dropout_2')(x)

    # Float32 output for numerical stability with mixed precision
    x = layers.Dense(num_classes, name='logits')(x)
    outputs = layers.Activation('softmax', dtype='float32', name='predictions')(x)

    model = keras.Model(inputs=inputs, outputs=outputs, name='EfficientNetB3_PlantDisease')
    return model, base_model

model, base_model = build_model(NUM_CLASSES, trainable_base=False)
model.summary(show_trainable=True, expand_nested=False)

# Count parameters
total_params = model.count_params()
trainable_params = sum(tf.size(w).numpy() for w in model.trainable_weights)
print(f"\nTotal params: {total_params:,}")
print(f"Trainable params: {trainable_params:,}")
print(f"Non-trainable params: {total_params - trainable_params:,}")

# %% --- CELL 9: Callbacks ---
def get_callbacks(phase='phase1'):
    return [
        callbacks.ModelCheckpoint(
            f'best_model_{phase}.keras',
            monitor='val_accuracy',
            save_best_only=True,
            mode='max',
            verbose=1
        ),
        callbacks.EarlyStopping(
            monitor='val_accuracy',
            patience=5,
            restore_best_weights=True,
            verbose=1,
            mode='max'
        ),
        callbacks.ReduceLROnPlateau(
            monitor='val_loss',
            factor=0.5,
            patience=3,
            min_lr=1e-7,
            verbose=1
        ),
        callbacks.CSVLogger(f'training_log_{phase}.csv'),
    ]

# %% --- CELL 10: Phase 1 - Feature Extraction ---
print("=" * 60)
print("PHASE 1: Feature Extraction (Frozen Backbone)")
print("=" * 60)

model.compile(
    optimizer=optimizers.Adam(learning_rate=cfg.LEARNING_RATE_P1),
    loss=keras.losses.CategoricalCrossentropy(label_smoothing=cfg.LABEL_SMOOTHING),
    metrics=['accuracy']
)

history_p1 = model.fit(
    train_ds,
    validation_data=val_ds,
    epochs=cfg.EPOCHS_PHASE1,
    callbacks=get_callbacks('phase1'),
    class_weight=class_weight_dict,
    verbose=1,
)

# %% --- CELL 11: Phase 2 - Fine-Tuning ---
# Free GPU memory from Phase 1 before starting Phase 2
gc.collect()
tf.keras.backend.clear_session()

# Reload best Phase 1 model to start fresh
model = keras.models.load_model('best_model_phase1.keras')
# Re-extract base_model reference
for layer in model.layers:
    if isinstance(layer, tf.keras.Model):
        base_model = layer
        break

print("\n" + "=" * 60)
print("PHASE 2: Fine-Tuning (Unfreezing Top Layers)")
print("=" * 60)

# Unfreeze the top 30% of base model layers
total_layers = len(base_model.layers)
freeze_until = int(total_layers * 0.7)
for layer in base_model.layers[:freeze_until]:
    layer.trainable = False
for layer in base_model.layers[freeze_until:]:
    layer.trainable = True

trainable_count = sum(1 for l in base_model.layers if l.trainable)
print(f"Base model layers: {total_layers}")
print(f"Frozen layers: {freeze_until}")
print(f"Trainable layers: {trainable_count}")

# Recompile with lower learning rate
model.compile(
    optimizer=optimizers.Adam(learning_rate=cfg.LEARNING_RATE_P2),
    loss=keras.losses.CategoricalCrossentropy(label_smoothing=cfg.LABEL_SMOOTHING),
    metrics=['accuracy']
)

history_p2 = model.fit(
    train_ds,
    validation_data=val_ds,
    epochs=cfg.EPOCHS_PHASE2,
    callbacks=get_callbacks('phase2'),
    class_weight=class_weight_dict,
    verbose=1,
)

# %% --- CELL 12: Training Visualization ---
def plot_training(h1, h2):
    fig, axes = plt.subplots(1, 2, figsize=(16, 5))
    p1_len = len(h1.history['accuracy'])

    # Combine histories
    acc = h1.history['accuracy'] + h2.history['accuracy']
    val_acc = h1.history['val_accuracy'] + h2.history['val_accuracy']
    loss = h1.history['loss'] + h2.history['loss']
    val_loss = h1.history['val_loss'] + h2.history['val_loss']
    epochs = range(1, len(acc) + 1)

    # Accuracy plot
    axes[0].plot(epochs, acc, 'b-', label='Train Accuracy', linewidth=2)
    axes[0].plot(epochs, val_acc, 'r-', label='Val Accuracy', linewidth=2)
    axes[0].axvline(x=p1_len, color='gray', linestyle='--', alpha=0.7, label='Fine-tune start')
    axes[0].set_title('Model Accuracy', fontsize=14, fontweight='bold')
    axes[0].set_xlabel('Epoch')
    axes[0].set_ylabel('Accuracy')
    axes[0].legend()
    axes[0].grid(True, alpha=0.3)

    # Loss plot
    axes[1].plot(epochs, loss, 'b-', label='Train Loss', linewidth=2)
    axes[1].plot(epochs, val_loss, 'r-', label='Val Loss', linewidth=2)
    axes[1].axvline(x=p1_len, color='gray', linestyle='--', alpha=0.7, label='Fine-tune start')
    axes[1].set_title('Model Loss', fontsize=14, fontweight='bold')
    axes[1].set_xlabel('Epoch')
    axes[1].set_ylabel('Loss')
    axes[1].legend()
    axes[1].grid(True, alpha=0.3)

    plt.tight_layout()
    plt.savefig('training_curves.png', dpi=150)
    plt.show()

plot_training(history_p1, history_p2)

# %% --- CELL 13: Evaluation ---
gc.collect()
tf.keras.backend.clear_session()

print("=" * 60)
print("FINAL EVALUATION")
print("=" * 60)

# Load best model
model = keras.models.load_model('best_model_phase2.keras')

# Get predictions — use smaller batch to avoid OOM during predict
EVAL_BATCH = 4
val_ds_eval = tf.keras.utils.image_dataset_from_directory(
    val_dir if val_dir else train_dir,
    image_size=(cfg.IMG_SIZE, cfg.IMG_SIZE),
    batch_size=EVAL_BATCH,
    label_mode='int',
    validation_split=cfg.VAL_SPLIT if val_dir is None else None,
    subset='validation' if val_dir is None else None,
    shuffle=False,
    seed=cfg.SEED,
)

y_true = np.concatenate([y.numpy() for _, y in val_ds_eval])
y_pred_probs = model.predict(val_ds_eval, verbose=1)
y_pred = np.argmax(y_pred_probs, axis=1)
del y_pred_probs  # Free ~31K × NUM_CLASSES float array
gc.collect()

# Classification report
report = classification_report(y_true, y_pred, target_names=class_names, digits=4)
print("\nClassification Report:")
print(report)

# Save report
with open('classification_report.txt', 'w') as f:
    f.write(report)

# Overall metrics
from sklearn.metrics import accuracy_score, precision_score, recall_score, f1_score
print(f"Overall Accuracy : {accuracy_score(y_true, y_pred):.4f}")
print(f"Macro Precision  : {precision_score(y_true, y_pred, average='macro'):.4f}")
print(f"Macro Recall     : {recall_score(y_true, y_pred, average='macro'):.4f}")
print(f"Macro F1-Score   : {f1_score(y_true, y_pred, average='macro'):.4f}")
print(f"Weighted F1-Score: {f1_score(y_true, y_pred, average='weighted'):.4f}")

# %% --- CELL 14: Confusion Matrix ---
cm = confusion_matrix(y_true, y_pred)
fig, ax = plt.subplots(figsize=(20, 18))
sns.heatmap(cm, annot=False, fmt='d', cmap='Blues',
            xticklabels=class_names, yticklabels=class_names, ax=ax)
ax.set_title('Confusion Matrix', fontsize=16, fontweight='bold')
ax.set_xlabel('Predicted', fontsize=12)
ax.set_ylabel('Actual', fontsize=12)
plt.xticks(rotation=90, fontsize=6)
plt.yticks(fontsize=6)
plt.tight_layout()
plt.savefig('confusion_matrix.png', dpi=150)
plt.show()

# Top confused pairs
cm_no_diag = cm.copy()
np.fill_diagonal(cm_no_diag, 0)
top_confused = []
for i in range(len(class_names)):
    for j in range(len(class_names)):
        if cm_no_diag[i, j] > 0:
            top_confused.append((class_names[i], class_names[j], cm_no_diag[i, j]))
top_confused.sort(key=lambda x: x[2], reverse=True)
print("\nTop 10 Most Confused Pairs:")
for actual, predicted, count in top_confused[:10]:
    print(f"  {actual} → {predicted}: {count}")

# %% --- CELL 15: Feature Visualization (Grad-CAM) ---
def make_gradcam_heatmap(img_array, model, last_conv_layer_name=None):
    """Generate Grad-CAM heatmap for leaf feature analysis."""
    if last_conv_layer_name is None:
        # Find last conv layer automatically
        for layer in reversed(model.layers):
            if 'conv' in layer.name.lower() or 'top_activation' in layer.name:
                last_conv_layer_name = layer.name
                break

    grad_model = keras.Model(
        model.inputs,
        [model.get_layer(last_conv_layer_name).output, model.output]
    )

    with tf.GradientTape() as tape:
        conv_outputs, predictions = grad_model(img_array)
        pred_index = tf.argmax(predictions[0])
        class_channel = predictions[:, pred_index]

    grads = tape.gradient(class_channel, conv_outputs)
    pooled_grads = tf.reduce_mean(grads, axis=(0, 1, 2))
    conv_outputs = conv_outputs[0]
    heatmap = conv_outputs @ pooled_grads[..., tf.newaxis]
    heatmap = tf.squeeze(heatmap)
    heatmap = tf.maximum(heatmap, 0) / (tf.math.reduce_max(heatmap) + 1e-8)
    return heatmap.numpy(), pred_index.numpy()

# Visualize Grad-CAM on sample images
fig, axes = plt.subplots(3, 4, figsize=(16, 12))
fig.suptitle('Grad-CAM: Leaf Feature Analysis', fontsize=16, fontweight='bold')

sample_classes_gradcam = class_names[::max(1, len(class_names)//6)][:6]

for idx, cls in enumerate(sample_classes_gradcam):
    cls_path = os.path.join(train_dir if val_dir is None else val_dir, cls)
    if not os.path.exists(cls_path):
        cls_path = os.path.join(train_dir, cls)
    img_files = [f for f in os.listdir(cls_path) if f.lower().endswith(('.jpg','.jpeg','.png'))]
    if not img_files:
        continue

    img = tf.keras.utils.load_img(os.path.join(cls_path, img_files[0]),
                                   target_size=(cfg.IMG_SIZE, cfg.IMG_SIZE))
    img_array = tf.keras.utils.img_to_array(img)
    img_array_batch = np.expand_dims(img_array, axis=0)

    heatmap, pred_idx = make_gradcam_heatmap(img_array_batch, model)

    # Original
    row = idx // 3
    col = (idx % 3) * 2 if idx < 3 else ((idx - 3) % 3) * 2
    r, c = idx // 3, (idx % 3) * 2

    if r < 3 and c < 4:
        axes[r, c].imshow(img_array / 255.0)
        axes[r, c].set_title(cls.split('___')[-1][:20], fontsize=8)
        axes[r, c].axis('off')

        # Heatmap overlay
        heatmap_resized = tf.image.resize(heatmap[..., np.newaxis],
                                           (cfg.IMG_SIZE, cfg.IMG_SIZE)).numpy().squeeze()
        axes[r, c+1].imshow(img_array / 255.0)
        axes[r, c+1].imshow(heatmap_resized, alpha=0.5, cmap='jet')
        axes[r, c+1].set_title(f'Pred: {class_names[pred_idx][:20]}', fontsize=7)
        axes[r, c+1].axis('off')

plt.tight_layout()
plt.savefig('gradcam_features.png', dpi=150)
plt.show()

# %% --- CELL 16: Export Model ---
# Save as SavedModel
model.save('plant_disease_efficientnetb3.keras')
print("Model saved: plant_disease_efficientnetb3.keras")

# Export to TFLite (int8 quantized for mobile deployment)
converter = tf.lite.TFLiteConverter.from_keras_model(model)
converter.optimizations = [tf.lite.Optimize.DEFAULT]

# Representative dataset for full integer quantization (limit to 20 batches)
def representative_dataset():
    for images, _ in val_ds_eval.take(20):
        for img in images:
            yield [tf.cast(tf.expand_dims(img, 0), tf.float32)]

converter.representative_dataset = representative_dataset
converter.target_spec.supported_ops = [
    tf.lite.OpsSet.TFLITE_BUILTINS_INT8,
    tf.lite.OpsSet.TFLITE_BUILTINS
]
converter.inference_input_type = tf.uint8
converter.inference_output_type = tf.uint8

tflite_model = converter.convert()
tflite_path = 'plant_disease_b3_int8.tflite'
with open(tflite_path, 'wb') as f:
    f.write(tflite_model)

print(f"TFLite model saved: {tflite_path}")
print(f"TFLite model size: {os.path.getsize(tflite_path) / (1024*1024):.1f} MB")

# Save class labels
with open('class_labels.txt', 'w') as f:
    for name in class_names:
        f.write(name + '\n')
print("Class labels saved: class_labels.txt")

# %% --- CELL 17: Summary ---
print("\n" + "=" * 60)
print("PIPELINE SUMMARY")
print("=" * 60)
print(f"Model         : EfficientNet-B3 (Transfer Learning)")
print(f"Input Size    : {cfg.IMG_SIZE}x{cfg.IMG_SIZE}x3")
print(f"Num Classes   : {NUM_CLASSES}")
print(f"Batch Size    : {cfg.BATCH_SIZE}")
print(f"Mixed Precision: Enabled (float16)")
print(f"Training      : 2-Phase (Frozen→Fine-tune)")
print(f"Augmentation  : Flip, Rotate, Zoom, Contrast, Brightness")
print(f"Regularization: Dropout({cfg.DROPOUT}), Label Smoothing({cfg.LABEL_SMOOTHING})")
print(f"Class Weights : Balanced (sklearn)")
print(f"Best Val Acc  : {max(history_p1.history['val_accuracy'] + history_p2.history['val_accuracy']):.4f}")
print(f"Exports       : .keras, .tflite (int8)")
print("=" * 60)

# Cleanup
gc.collect()
