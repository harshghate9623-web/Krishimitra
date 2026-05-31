import os
import sys
import numpy as np
import tensorflow as tf
from PIL import Image

def convert_float32(model_path, output_path):
    print("Loading Keras model...")
    model = tf.keras.models.load_model(model_path)
    
    print("Converting to Float32 TFLite...")
    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    tflite_model = converter.convert()
    
    with open(output_path, 'wb') as f:
        f.write(tflite_model)
    print(f"✅ Success: Float32 TFLite model saved to {output_path}")

def convert_int8(model_path, output_path, sample_dir_path):
    print("Loading Keras model...")
    model = tf.keras.models.load_model(model_path)
    
    print("Configuring Int8 Quantization...")
    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    
    # Representative dataset calibration generator
    def representative_dataset_gen():
        img_files = []
        for root, _, files in os.walk(sample_dir_path):
            for f in files:
                if f.lower().endswith(('.jpg', '.jpeg', '.png', '.bmp')):
                    img_files.append(os.path.join(root, f))
                    if len(img_files) >= 100:  # 100 sample images are enough for calibration
                        break
            if len(img_files) >= 100:
                break
                
        if not img_files:
            print("⚠️ Warning: No calibration images found in sample directory. Using dummy random inputs (not recommended for accuracy).")
            for _ in range(100):
                yield [np.random.uniform(0, 255, (1, 224, 224, 3)).astype(np.float32)]
            return
            
        print(f"Calibrating using {len(img_files)} images from: {sample_dir_path}")
        for img_path in img_files:
            try:
                img = Image.open(img_path).convert('RGB').resize((224, 224))
                arr = np.array(img, dtype=np.float32)
                yield [np.expand_dims(arr, axis=0)]
            except Exception:
                continue

    converter.representative_dataset = representative_dataset_gen
    converter.target_spec.supported_ops = [
        tf.lite.OpsSet.TFLITE_BUILTINS_INT8,
        tf.lite.OpsSet.TFLITE_BUILTINS
    ]
    converter.inference_input_type = tf.uint8
    converter.inference_output_type = tf.uint8
    
    print("Converting to quantized TFLite (this might take a few minutes)...")
    tflite_model = converter.convert()
    
    with open(output_path, 'wb') as f:
        f.write(tflite_model)
    print(f"✅ Success: Int8 quantized TFLite model saved to {output_path}")

if __name__ == '__main__':
    model_file = 'plant_disease_efficientnetb3 (2).keras'
    output_float = 'plant_disease_model.tflite'
    output_int8 = 'plant_disease_int8.tflite'
    
    # Edit this path to point to a folder containing some sample leaf images from your dataset
    # (used for Int8 calibration)
    sample_images_dir = './flat_dataset' 
    
    print("--- TFLITE CONVERSION SCRIPT ---")
    print("Select conversion mode:")
    print("1. Float32 (Fast, no sample dataset required, large file size ~190MB)")
    print("2. Int8 Quantized (Optimized for Android app, requires sample images, small file size ~45MB)")
    
    choice = input("Enter choice (1 or 2): ").strip()
    
    if choice == '1':
        convert_float32(model_file, output_float)
    elif choice == '2':
        if not os.path.exists(sample_images_dir):
            print(f"⚠️ Sample images folder '{sample_images_dir}' not found.")
            sample_images_dir = input("Please enter the path to a folder containing sample leaf images: ").strip()
        convert_int8(model_file, output_int8, sample_images_dir)
    else:
        print("Invalid choice.")
