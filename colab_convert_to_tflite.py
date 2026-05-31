#!/usr/bin/env python
# ============================================================================
# KrishiMitra — Convert .keras (mixed_float16) → int8 TFLite  (Google Colab)
# ============================================================================
# The model was trained with mixed_float16 precision. TFLite built-in ops
# don't support float16, so this script:
#   1. Loads the model
#   2. Clones it to pure float32  (fixes the ConverterError)
#   3. Quantizes to int8 for the Android app
#   4. Runs a sanity check & auto-downloads the result
# ============================================================================

# %% --- CELL 1: Upload your .keras model ---
from google.colab import files
import os

MODEL_NAME = 'plant_disease_efficientnetb3 (2).keras'
if not os.path.exists(MODEL_NAME):
    print("📤 Please upload your .keras model file...")
    uploaded = files.upload()
    MODEL_NAME = list(uploaded.keys())[0]
    print(f"✅ Uploaded: {MODEL_NAME}  ({os.path.getsize(MODEL_NAME) / (1024*1024):.1f} MB)")
else:
    print(f"✅ Model already present: {MODEL_NAME}  ({os.path.getsize(MODEL_NAME) / (1024*1024):.1f} MB)")

# %% --- CELL 2: Load model & convert to float32 ---
import tensorflow as tf
import numpy as np
import json

print(f"TensorFlow {tf.__version__}")

# ---- CRITICAL: Set float32 policy BEFORE loading ----
tf.keras.mixed_precision.set_global_policy('float32')

print("Loading model (30-60 seconds)...")
model = tf.keras.models.load_model(MODEL_NAME, compile=False)

print(f"✅ Model loaded!")
print(f"   Input shape : {model.input_shape}")
print(f"   Output shape: {model.output_shape}")
print(f"   Parameters  : {model.count_params():,}")

_, img_h, img_w, img_c = model.input_shape
num_classes = model.output_shape[-1]

# ---- Clone model from mixed_float16 → pure float32 ----
# The model was trained with mixed_float16 policy. TFLite built-in ops
# don't understand float16 tensors, so we must rebuild the entire model
# graph in float32. This is a 3-step process:
#   1. Extract all weights as float32 numpy arrays
#   2. Get model config JSON, replace "mixed_float16"/"float16" → "float32"
#   3. Rebuild model from the modified config and set weights
print("\n🔄 Converting model from mixed_float16 → float32...")

# Step 1: Extract weights, cast any float16 to float32
weights_f32 = []
for w in model.get_weights():
    if w.dtype == np.float16:
        weights_f32.append(w.astype(np.float32))
    else:
        weights_f32.append(w)
print(f"   Extracted {len(weights_f32)} weight arrays")

# Step 2: Modify model config to replace all float16 references
config = model.get_config()
config_json = json.dumps(config)
# Count replacements for logging
f16_count = config_json.count('"mixed_float16"') + config_json.count('"float16"')
config_json = config_json.replace('"mixed_float16"', '"float32"')
config_json = config_json.replace('"float16"', '"float32"')
new_config = json.loads(config_json)
print(f"   Replaced {f16_count} float16 references in model config")

# Step 3: Rebuild model in float32
model_class = model.__class__  # Save reference before clearing session
tf.keras.backend.clear_session()
tf.keras.mixed_precision.set_global_policy('float32')

USE_FLEX = False
try:
    model_f32 = model_class.from_config(new_config)
    model_f32.set_weights(weights_f32)
    print(f"✅ Float32 model built successfully!")

    # Quick verification
    dummy = np.random.uniform(0, 255, (1, img_h, img_w, img_c)).astype(np.float32)
    pred = model_f32.predict(dummy, verbose=0)
    print(f"   Sanity check — prediction sum: {pred.sum():.4f} (expect ~1.0 for softmax)")

except Exception as e:
    print(f"\n⚠️  Float32 clone failed: {e}")
    print("   Falling back to SELECT_TF_OPS mode (uses original float16 model)...")
    print("   NOTE: Your Android app will need the tensorflow-lite-select-tf-ops dependency.")
    # Reload the original model since we cleared the session
    model_f32 = tf.keras.models.load_model(MODEL_NAME, compile=False)
    USE_FLEX = True

# %% --- CELL 3: Convert to int8 TFLite ---
print("\n" + "=" * 60)
print("CONVERTING TO INT8 TFLITE")
print("=" * 60)

converter = tf.lite.TFLiteConverter.from_keras_model(model_f32)
converter.optimizations = [tf.lite.Optimize.DEFAULT]

# Representative dataset for int8 calibration (synthetic images in [0, 255])
NUM_CALIBRATION_SAMPLES = 200

def representative_dataset():
    for _ in range(NUM_CALIBRATION_SAMPLES):
        sample = np.random.uniform(0.0, 255.0, size=(1, img_h, img_w, img_c)).astype(np.float32)
        yield [sample]

converter.representative_dataset = representative_dataset

if USE_FLEX:
    # Fallback: allow TF Flex delegate for float16 ops
    converter.target_spec.supported_ops = [
        tf.lite.OpsSet.TFLITE_BUILTINS_INT8,
        tf.lite.OpsSet.TFLITE_BUILTINS,
        tf.lite.OpsSet.SELECT_TF_OPS,
    ]
    converter._experimental_lower_tensor_list_ops = False
else:
    # Normal: pure int8 built-in ops (no extra Android dependency needed)
    converter.target_spec.supported_ops = [
        tf.lite.OpsSet.TFLITE_BUILTINS_INT8,
        tf.lite.OpsSet.TFLITE_BUILTINS,
    ]

converter.inference_input_type  = tf.uint8
converter.inference_output_type = tf.uint8

print(f"Mode: {'SELECT_TF_OPS (flex delegate)' if USE_FLEX else 'Pure TFLITE_BUILTINS_INT8'}")
print("Converting (this takes 1-3 minutes)...")
tflite_model = converter.convert()

# Save
TFLITE_NAME = 'plant_disease_int8.tflite'
with open(TFLITE_NAME, 'wb') as f:
    f.write(tflite_model)

size_mb = os.path.getsize(TFLITE_NAME) / (1024 * 1024)
print(f"\n✅ Saved: {TFLITE_NAME}  ({size_mb:.1f} MB)")

# %% --- CELL 4: Sanity check ---
print("\n" + "=" * 60)
print("SANITY CHECK")
print("=" * 60)

interpreter = tf.lite.Interpreter(model_path=TFLITE_NAME)
interpreter.allocate_tensors()

input_details  = interpreter.get_input_details()
output_details = interpreter.get_output_details()

print(f"Input  → dtype: {input_details[0]['dtype'].__name__},  shape: {input_details[0]['shape']}")
print(f"Output → dtype: {output_details[0]['dtype'].__name__}, shape: {output_details[0]['shape']}")

# Run a dummy inference
dummy = np.random.randint(0, 256, size=input_details[0]['shape'], dtype=np.uint8)
interpreter.set_tensor(input_details[0]['index'], dummy)
interpreter.invoke()
output = interpreter.get_tensor(output_details[0]['index'])
print(f"Dummy inference output range: [{output.min()}, {output.max()}]")
print("✅ TFLite model runs correctly!\n")

# Verify class count
print(f"⚠️  Your model has {num_classes} output classes.")
print(f"   Make sure your app's labels.txt also has exactly {num_classes} lines.")
if USE_FLEX:
    print(f"\n⚠️  IMPORTANT: Since SELECT_TF_OPS was used, add this to your app's build.gradle.kts:")
    print(f'   implementation("org.tensorflow:tensorflow-lite-select-tf-ops:2.16.1")')

# %% --- CELL 5: Download ---
print("\n📥 Downloading TFLite model...")
files.download(TFLITE_NAME)

print("\n🎉 Done! Copy plant_disease_int8.tflite into your Android app's")
print("   app/src/main/assets/ folder (replacing the old one) and rebuild.")
