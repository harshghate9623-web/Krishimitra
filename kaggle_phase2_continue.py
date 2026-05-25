#!/usr/bin/env python
# ============================================================================
# KrishiMitra - PHASE 2 CONTINUATION
# ============================================================================
# Prerequisite: You must have best_model_phase1.keras from Phase 1 training.
# Upload it as a Kaggle dataset or place it in /kaggle/working/
# ============================================================================

# %% --- CELL A: Setup & Imports ---
import os
import gc
import shutil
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
from tensorflow.keras import mixed_precision
from sklearn.metrics import classification_report, confusion_matrix

# Clear any leftover state
tf.keras.backend.clear_session()
gc.collect()

print(f"TensorFlow version: {tf.__version__}")
print(f"GPUs available: {tf.config.list_physical_devices('GPU')}")

# Enable memory growth
gpus = tf.config.list_physical_devices('GPU')
if gpus:
    for gpu in gpus:
        tf.config.experimental.set_memory_growth(gpu, True)
    print(f"GPU memory growth enabled for {len(gpus)} GPU(s)")

# Mixed precision
policy = mixed_precision.Policy('mixed_float16')
mixed_precision.set_global_policy(policy)
print(f"Mixed precision policy: {policy.name}")

# %% --- CELL B: Configuration ---
class Config:
    DATASET_DIR = '/kaggle/input/complete-plant-disease'
    IMG_SIZE = 224
    BATCH_SIZE = 8
    EPOCHS_PHASE2 = 15
    LEARNING_RATE_P2 = 1e-5
    SEED = 42
    VAL_SPLIT = 0.2
    DROPOUT = 0.4
    LABEL_SMOOTHING = 0.1
    PREFETCH = tf.data.AUTOTUNE

cfg = Config()
tf.random.set_seed(cfg.SEED)
np.random.seed(cfg.SEED)

# ---- Locate your Phase 1 model ----
# Try common locations where you might have uploaded it
PHASE1_MODEL_PATH = None
candidates = [
    '/kaggle/working/best_model_phase1.keras',
    '/kaggle/input/best_model_phase1.keras',
    # If uploaded as a Kaggle dataset, the path will be like:
    # '/kaggle/input/<your-dataset-name>/best_model_phase1.keras'
]
# Also search /kaggle/input/ recursively for the file
for root, dirs, files in os.walk('/kaggle/input'):
    for f in files:
        if f == 'best_model_phase1.keras':
            candidates.append(os.path.join(root, f))

for path in candidates:
    if os.path.exists(path):
        PHASE1_MODEL_PATH = path
        break

if PHASE1_MODEL_PATH is None:
    print("❌ ERROR: best_model_phase1.keras not found!")
    print("   Upload it as a Kaggle dataset or place in /kaggle/working/")
    print("   Searched in:", candidates)
else:
    print(f"✅ Phase 1 model found: {PHASE1_MODEL_PATH}")
    print(f"   Size: {os.path.getsize(PHASE1_MODEL_PATH) / (1024*1024):.1f} MB")

# %% --- CELL C: Rebuild Dataset Structure ---
# We must recreate the exact same flat dataset + class ordering from Phase 1
base = Path(cfg.DATASET_DIR)

# Auto-detect dataset root (Crop/Disease/images hierarchy)
dataset_root = base
for child in sorted(base.iterdir()):
    if child.is_dir():
        grandchildren = [gc for gc in child.iterdir() if gc.is_dir()]
        if grandchildren:
            has_deeper = any(
                any(ggc.is_dir() for ggc in gc.iterdir()) for gc in grandchildren
            )
            if has_deeper:
                dataset_root = child
                break

print("Dataset root:", dataset_root)
crop_folders = sorted([p for p in dataset_root.iterdir() if p.is_dir()])
print(f"Found {len(crop_folders)} crop folders")

# Flatten into Crop___Disease symlinked structure
FLAT_DIR = '/kaggle/working/flat_dataset'
flat_path = Path(FLAT_DIR)
if flat_path.exists():
    shutil.rmtree(flat_path)
os.makedirs(flat_path, exist_ok=True)

total_classes = 0
total_images = 0
for crop_dir in crop_folders:
    for disease_dir in sorted(crop_dir.iterdir()):
        if not disease_dir.is_dir():
            continue
        class_name = f"{crop_dir.name}___{disease_dir.name}"
        link_path = flat_path / class_name
        os.symlink(str(disease_dir), str(link_path))
        img_count = len([f for f in disease_dir.iterdir()
                         if f.suffix.lower() in ('.jpg','.jpeg','.png','.bmp')])
        total_classes += 1
        total_images += img_count

print(f"✅ Flattened: {total_classes} classes, {total_images} images")

train_dir = FLAT_DIR
val_dir = None

# Get class names and counts
class_names = sorted([d for d in os.listdir(train_dir)
                      if os.path.isdir(os.path.join(train_dir, d))])
NUM_CLASSES = len(class_names)

class_counts = {}
for cls in class_names:
    cls_path = os.path.join(train_dir, cls)
    class_counts[cls] = len([f for f in os.listdir(cls_path)
                             if f.lower().endswith(('.jpg','.jpeg','.png','.bmp'))])

print(f"Total classes: {NUM_CLASSES}")
print(f"Total images: {sum(class_counts.values())}")

# %% --- CELL D: Oversample Minority Classes ---
MIN_SAMPLES = 200
minority_classes = {cls: cnt for cls, cnt in class_counts.items() if cnt < MIN_SAMPLES}
print(f"\n⚠️  {len(minority_classes)} classes have < {MIN_SAMPLES} images — oversampling...")

for cls, count in minority_classes.items():
    cls_dir = Path(train_dir) / cls
    orig_files = [cls_dir / f for f in os.listdir(cls_dir)
                  if f.lower().endswith(('.jpg','.jpeg','.png','.bmp'))]
    if not orig_files:
        continue

    real_target = cls_dir.resolve()
    os.unlink(cls_dir)
    os.makedirs(cls_dir)

    for f in real_target.iterdir():
        if f.suffix.lower() in ('.jpg','.jpeg','.png','.bmp'):
            shutil.copy2(str(f), str(cls_dir / f.name))

    existing = [f for f in cls_dir.iterdir()]
    copies_needed = MIN_SAMPLES - len(existing)
    for i in range(copies_needed):
        src = existing[i % len(existing)]
        dst = cls_dir / f"oversample_{i}_{src.name}"
        shutil.copy2(str(src), str(dst))
    new_count = len(list(cls_dir.iterdir()))
    print(f"  {cls}: {count} → {new_count}")

# Recount
for cls in class_names:
    cls_path = os.path.join(train_dir, cls)
    class_counts[cls] = len([f for f in os.listdir(cls_path)
                             if f.lower().endswith(('.jpg','.jpeg','.png','.bmp'))])

print(f"\n✅ After oversampling: {sum(class_counts.values())} total images")
print(f"   Min class: {min(class_counts.values())}, Max: {max(class_counts.values())}")

# %% --- CELL E: Data Pipeline ---
data_augmentation = keras.Sequential([
    layers.RandomFlip("horizontal_and_vertical"),
    layers.RandomRotation(0.3),
    layers.RandomZoom((-0.15, 0.15)),
    layers.RandomContrast(0.2),
    layers.RandomBrightness(0.1),
    layers.RandomTranslation(0.1, 0.1),
], name="data_augmentation")

# Create train/val split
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

# %% --- CELL F: Compute Class Weights ---
total_samples = sum(class_counts.values())
n_classes = len(class_names)
class_weight_dict = {}
for i, cls in enumerate(class_names):
    class_weight_dict[i] = total_samples / (n_classes * class_counts[cls])

print(f"Class weights: {len(class_weight_dict)} classes")
print(f"Weight range: [{min(class_weight_dict.values()):.3f}, {max(class_weight_dict.values()):.3f}]")

# %% --- CELL G: Load Phase 1 Model & Start Phase 2 Fine-Tuning ---
print("=" * 60)
print("PHASE 2: Fine-Tuning (Loading Phase 1 Model)")
print("=" * 60)

model = keras.models.load_model(PHASE1_MODEL_PATH)
print(f"✅ Model loaded from: {PHASE1_MODEL_PATH}")
print(f"   Output classes: {model.output_shape[-1]}")

# Find the EfficientNet base model inside
base_model = None
for layer in model.layers:
    if isinstance(layer, tf.keras.Model):
        base_model = layer
        break

if base_model is None:
    print("⚠️  Could not find nested base model, unfreezing top layers of full model")
    base_model = model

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

# Compile with low learning rate
model.compile(
    optimizer=optimizers.Adam(learning_rate=cfg.LEARNING_RATE_P2),
    loss=keras.losses.CategoricalCrossentropy(label_smoothing=cfg.LABEL_SMOOTHING),
    metrics=['accuracy']
)

# Callbacks
phase2_callbacks = [
    callbacks.ModelCheckpoint(
        'best_model_phase2.keras',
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
    callbacks.CSVLogger('training_log_phase2.csv'),
]

# Train Phase 2
history_p2 = model.fit(
    train_ds,
    validation_data=val_ds,
    epochs=cfg.EPOCHS_PHASE2,
    callbacks=phase2_callbacks,
    class_weight=class_weight_dict,
    verbose=1,
)

# %% --- CELL H: Training Curves ---
fig, axes = plt.subplots(1, 2, figsize=(14, 5))

epochs = range(1, len(history_p2.history['accuracy']) + 1)

axes[0].plot(epochs, history_p2.history['accuracy'], 'b-', label='Train Acc', linewidth=2)
axes[0].plot(epochs, history_p2.history['val_accuracy'], 'r-', label='Val Acc', linewidth=2)
axes[0].set_title('Phase 2: Accuracy', fontsize=14, fontweight='bold')
axes[0].set_xlabel('Epoch')
axes[0].set_ylabel('Accuracy')
axes[0].legend()
axes[0].grid(True, alpha=0.3)

axes[1].plot(epochs, history_p2.history['loss'], 'b-', label='Train Loss', linewidth=2)
axes[1].plot(epochs, history_p2.history['val_loss'], 'r-', label='Val Loss', linewidth=2)
axes[1].set_title('Phase 2: Loss', fontsize=14, fontweight='bold')
axes[1].set_xlabel('Epoch')
axes[1].set_ylabel('Loss')
axes[1].legend()
axes[1].grid(True, alpha=0.3)

plt.tight_layout()
plt.savefig('training_curves_phase2.png', dpi=150)
plt.show()

print(f"Best val accuracy: {max(history_p2.history['val_accuracy']):.4f}")

# %% --- CELL I: Evaluation ---
gc.collect()
tf.keras.backend.clear_session()

print("=" * 60)
print("FINAL EVALUATION")
print("=" * 60)

model = keras.models.load_model('best_model_phase2.keras')

EVAL_BATCH = 4
val_ds_eval = tf.keras.utils.image_dataset_from_directory(
    train_dir,
    image_size=(cfg.IMG_SIZE, cfg.IMG_SIZE),
    batch_size=EVAL_BATCH,
    label_mode='int',
    validation_split=cfg.VAL_SPLIT,
    subset='validation',
    shuffle=False,
    seed=cfg.SEED,
)

y_true = np.concatenate([y.numpy() for _, y in val_ds_eval])
y_pred_probs = model.predict(val_ds_eval, verbose=1)
y_pred = np.argmax(y_pred_probs, axis=1)
del y_pred_probs
gc.collect()

# Classification report — use labels=range(NUM_CLASSES) to handle classes
# missing from the val split (they'll show 0.0 instead of crashing)
from sklearn.metrics import accuracy_score, precision_score, recall_score, f1_score
all_labels = list(range(NUM_CLASSES))
report = classification_report(
    y_true, y_pred,
    labels=all_labels,
    target_names=class_names,
    digits=4,
    zero_division=0
)
print("\nClassification Report:")
print(report)

with open('classification_report.txt', 'w') as f:
    f.write(report)

# Count how many classes actually appeared in validation
classes_in_val = len(np.unique(y_true))
print(f"Classes in validation set: {classes_in_val} / {NUM_CLASSES}")
print(f"Overall Accuracy : {accuracy_score(y_true, y_pred):.4f}")
print(f"Macro Precision  : {precision_score(y_true, y_pred, average='macro', zero_division=0):.4f}")
print(f"Macro Recall     : {recall_score(y_true, y_pred, average='macro', zero_division=0):.4f}")
print(f"Macro F1-Score   : {f1_score(y_true, y_pred, average='macro', zero_division=0):.4f}")
print(f"Weighted F1-Score: {f1_score(y_true, y_pred, average='weighted', zero_division=0):.4f}")

# %% --- CELL J: Confusion Matrix ---
cm = confusion_matrix(y_true, y_pred, labels=all_labels)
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

# %% --- CELL K: Grad-CAM Feature Visualization ---
def make_gradcam_heatmap(img_array, model, last_conv_layer_name=None):
    """Generate Grad-CAM heatmap for leaf feature analysis."""
    if last_conv_layer_name is None:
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

# Show Grad-CAM for 6 sample classes
fig, axes = plt.subplots(3, 4, figsize=(16, 12))
fig.suptitle('Grad-CAM: Leaf Feature Analysis', fontsize=16, fontweight='bold')

sample_classes_gradcam = class_names[::max(1, len(class_names)//6)][:6]

for idx, cls in enumerate(sample_classes_gradcam):
    cls_path = os.path.join(train_dir, cls)
    img_files = [f for f in os.listdir(cls_path)
                 if f.lower().endswith(('.jpg','.jpeg','.png'))
                 and not f.startswith('oversample_')]  # skip oversampled copies
    if not img_files:
        img_files = [f for f in os.listdir(cls_path) if f.lower().endswith(('.jpg','.jpeg','.png'))]
    if not img_files:
        continue

    img = tf.keras.utils.load_img(os.path.join(cls_path, img_files[0]),
                                   target_size=(cfg.IMG_SIZE, cfg.IMG_SIZE))
    img_array = tf.keras.utils.img_to_array(img)
    img_array_batch = np.expand_dims(img_array, axis=0)

    try:
        heatmap, pred_idx = make_gradcam_heatmap(img_array_batch, model)
    except Exception as e:
        print(f"  Grad-CAM failed for {cls}: {e}")
        continue

    r, c = idx // 3, (idx % 3) * 2

    if r < 3 and c < 4:
        axes[r, c].imshow(img_array / 255.0)
        axes[r, c].set_title(cls.split('___')[-1][:25], fontsize=8)
        axes[r, c].axis('off')

        heatmap_resized = tf.image.resize(heatmap[..., np.newaxis],
                                           (cfg.IMG_SIZE, cfg.IMG_SIZE)).numpy().squeeze()
        axes[r, c+1].imshow(img_array / 255.0)
        axes[r, c+1].imshow(heatmap_resized, alpha=0.5, cmap='jet')
        axes[r, c+1].set_title(f'Pred: {class_names[pred_idx][:20]}', fontsize=7)
        axes[r, c+1].axis('off')

plt.tight_layout()
plt.savefig('gradcam_features.png', dpi=150)
plt.show()

# %% --- CELL L: Export Models ---
# Save final Keras model
model.save('plant_disease_efficientnetb3.keras')
print("✅ Saved: plant_disease_efficientnetb3.keras")

# Export to TFLite (int8 quantized for KrishiMitra Android app)
converter = tf.lite.TFLiteConverter.from_keras_model(model)
converter.optimizations = [tf.lite.Optimize.DEFAULT]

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

print(f"✅ Saved: {tflite_path} ({os.path.getsize(tflite_path) / (1024*1024):.1f} MB)")

# Save class labels
with open('class_labels.txt', 'w') as f:
    for name in class_names:
        f.write(name + '\n')
print("✅ Saved: class_labels.txt")

# %% --- CELL M: Final Summary ---
print("\n" + "=" * 60)
print("PIPELINE SUMMARY")
print("=" * 60)
print(f"Model         : EfficientNet-B3 (Transfer Learning)")
print(f"Input Size    : {cfg.IMG_SIZE}x{cfg.IMG_SIZE}x3")
print(f"Num Classes   : {NUM_CLASSES}")
print(f"Batch Size    : {cfg.BATCH_SIZE}")
print(f"Mixed Precision: Enabled (float16)")
print(f"Phase 2 Epochs: {cfg.EPOCHS_PHASE2}")
print(f"Best Val Acc  : {max(history_p2.history['val_accuracy']):.4f}")
print(f"Augmentation  : Flip, Rotate, Zoom, Contrast, Brightness")
print(f"Regularization: Dropout({cfg.DROPOUT}), LabelSmooth({cfg.LABEL_SMOOTHING})")
print(f"Exports       : .keras, .tflite (int8), class_labels.txt")
print("=" * 60)

gc.collect()
