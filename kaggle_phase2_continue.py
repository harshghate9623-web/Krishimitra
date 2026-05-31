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

# Flatten and Balance dataset (via file-level symlinks)
# We map each Crop/Disease category to flat_dataset/Crop___Disease.
# To prevent class imbalance bias (e.g. towards Chilli), we apply exact class balancing:
# - If a class has > TARGET_SAMPLES_PER_CLASS, we randomly select TARGET_SAMPLES_PER_CLASS images.
# - If a class has < TARGET_SAMPLES_PER_CLASS, we duplicate symlinks to reach TARGET_SAMPLES_PER_CLASS.
# This ensures every crop/disease has exactly equal representation in training and validation.

FLAT_DIR = '/kaggle/working/flat_dataset'
flat_path = Path(FLAT_DIR)
if flat_path.exists():
    shutil.rmtree(flat_path)
os.makedirs(flat_path, exist_ok=True)

TARGET_SAMPLES_PER_CLASS = 600
total_classes = 0
total_images = 0

for crop_dir in crop_folders:
    for disease_dir in sorted(crop_dir.iterdir()):
        if not disease_dir.is_dir():
            continue
        
        class_name = f"{crop_dir.name}___{disease_dir.name}"
        link_path = flat_path / class_name
        os.makedirs(link_path, exist_ok=True)
        
        # Get list of all original images
        img_files = sorted([f for f in disease_dir.iterdir()
                            if f.suffix.lower() in ('.jpg', '.jpeg', '.png', '.bmp')])
        num_orig = len(img_files)
        if num_orig == 0:
            continue
            
        # Select exactly TARGET_SAMPLES_PER_CLASS files
        if num_orig >= TARGET_SAMPLES_PER_CLASS:
            # Undersample: randomly select target number without replacement
            selected_files = np.random.choice(img_files, size=TARGET_SAMPLES_PER_CLASS, replace=False)
        else:
            # Oversample: keep all original and duplicate some
            selected_files = list(img_files)
            copies_needed = TARGET_SAMPLES_PER_CLASS - num_orig
            for i in range(copies_needed):
                selected_files.append(img_files[i % num_orig])
                
        # Create symlinks in the flat directory
        for idx, f in enumerate(selected_files):
            # If duplicated, give unique filenames to avoid collision
            link_name = f"balanced_{idx}_{f.name}"
            os.symlink(str(f), str(link_path / link_name))
            
        final_count = len(list(link_path.iterdir()))
        total_classes += 1
        total_images += final_count

print(f"\n✅ Balanced dataset created at: {FLAT_DIR}")
print(f"   Total classes: {total_classes}")
print(f"   Total images : {total_images} (exactly {TARGET_SAMPLES_PER_CLASS} per class)")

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
print(f"Min class: {min(class_counts.values())}, Max: {max(class_counts.values())}")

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

def leaf_feature_enhancement(images):
    """
    Enhance Color, Texture, Lesion, and Vein features to match Android app pre-processing.
    1. YUV Contrast Stretching: enhances disease spot colors and leaf color variations.
    2. Laplacian Sharpening: sharpens lesion boundaries, spots, veins, and textures.
    """
    # 1. YUV Adaptive Contrast Stretching
    images_normalized = images / 255.0
    yuv = tf.image.rgb_to_yuv(images_normalized)
    y, u, v = tf.split(yuv, 3, axis=-1)
    
    # Calculate stats per image in the batch
    mean_y = tf.reduce_mean(y, axis=[1, 2, 3], keepdims=True)
    std_y = tf.math.reduce_std(y, axis=[1, 2, 3], keepdims=True)
    min_y = tf.reduce_min(y, axis=[1, 2, 3], keepdims=True)
    max_y = tf.reduce_max(y, axis=[1, 2, 3], keepdims=True)
    range_y = max_y - min_y
    
    # Stretched Y
    stretched_y = (y - min_y) / (range_y + 1e-5)
    # Soft blend: 60% stretched, 40% original
    blended_y = 0.6 * stretched_y + 0.4 * y
    
    # Conditionally apply stretch only if Y channel std < 30/255 (~0.117) or mean outside [75/255, 180/255] (~0.294, ~0.706)
    cond = (std_y < 0.117) | (mean_y < 0.294) | (mean_y > 0.706)
    new_y = tf.where(cond, blended_y, y)
    
    # Reconstruct RGB
    yuv_enhanced = tf.concat([new_y, u, v], axis=-1)
    rgb_enhanced = tf.image.yuv_to_rgb(yuv_enhanced) * 255.0
    
    # 2. Laplacian Soft Sharpening (separate channels)
    sharpen_kernel = tf.constant([
        [ 0.0, -0.2,  0.0],
        [-0.2,  1.8, -0.2],
        [ 0.0, -0.2,  0.0]
    ], dtype=tf.float32)
    # Shape for depthwise conv: [filter_height, filter_width, in_channels, channel_multiplier]
    kernel_stack = tf.stack([sharpen_kernel, sharpen_kernel, sharpen_kernel], axis=-1)
    kernel_stack = tf.expand_dims(kernel_stack, axis=-1)
    
    sharpened = tf.nn.depthwise_conv2d(rgb_enhanced, kernel_stack, strides=[1, 1, 1, 1], padding='SAME')
    return tf.clip_by_value(sharpened, 0.0, 255.0)

# Optimize pipeline for GPU
# NOTE: .cache() removed — dataset is too large (~157K images) to fit in RAM.
# OS-level file caching + .prefetch() keeps the GPU fed efficiently.
def prepare_dataset(ds, augment=False):
    # Apply YUV contrast stretching & sharpening to enhance leaf & disease features
    ds = ds.map(lambda x, y: (leaf_feature_enhancement(x), y),
                num_parallel_calls=cfg.PREFETCH)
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

# %% --- CELL H: Export Models & Auto-Download ---
print("\n" + "=" * 60)
print("EXPORTING MODELS")
print("=" * 60)

# Save final Keras model
model.save('plant_disease_efficientnetb3.keras')
print("✅ Saved Keras model: plant_disease_efficientnetb3.keras")

# Export to TFLite (int8/uint8 quantized for KrishiMitra Android app)
print("Converting model to TFLite (int8 quantized)...")
converter = tf.lite.TFLiteConverter.from_keras_model(model)
converter.optimizations = [tf.lite.Optimize.DEFAULT]

# Use val_ds directly for representative dataset calibration
def representative_dataset():
    for images, _ in val_ds.take(20):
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

print(f"✅ Saved TFLite model: {tflite_path} ({os.path.getsize(tflite_path) / (1024*1024):.1f} MB)")

# Save class labels
with open('class_labels.txt', 'w') as f:
    for name in class_names:
        f.write(name + '\n')
print("✅ Saved class labels: class_labels.txt")

# Create a zip archive containing only the essential model files
import zipfile
from IPython.display import HTML, display

zip_name = 'krishimitra_model.zip'
files_to_zip = ['plant_disease_efficientnetb3.keras', 'plant_disease_b3_int8.tflite', 'class_labels.txt']

print(f"\n📦 Packaging model files into {zip_name}...")
with zipfile.ZipFile(zip_name, 'w') as zipf:
    for f in files_to_zip:
        if os.path.exists(f):
            zipf.write(f)
            print(f"  Added to archive: {f}")

print(f"✅ Created archive: {zip_name}")
print("Triggering automatic download...")
display(HTML(f'<a id="download_link" href="{zip_name}" download>Click here to download if it does not start automatically</a>'))
display(HTML('<script>document.getElementById("download_link").click();</script>'))

# Final clean up
gc.collect()
