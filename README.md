# KrishiMitra (कृषिमित्र) — Smart Agriculture & Crop Advisory

**KrishiMitra** (meaning *Farmer's Friend*) is an AI-powered smart agriculture assistant Android application designed to empower farmers with real-time diagnostic tools, crop disease classification, weather forecasts, market price trends, and localized advisory services.

By combining on-device machine learning with large language models (LLMs) and interactive augmented reality (AR) concepts, KrishiMitra makes scientific farming guidance accessible directly on the field.

---

## 🌟 Key Features

*   **Real-time Crop Disease Classifier**: 
    Instantly scan and detect crop leaves using the device camera. The app utilizes a custom-trained **EfficientNet-B3** image classification model, fully optimized and quantized to **TensorFlow Lite (INT8)** to execute high-accuracy inference locally on the device (CPU/GPU) without requiring an internet connection.
*   **AR-Guided Live Scanner**: 
    Uses interactive camera views and real-time overlays to guide farmers in positioning crop leaves properly for accurate diagnoses.
*   **AI Farmer Advisory**: 
    Powered by **Google Gemini** and **Groq APIs**, farmers can ask detailed questions about plant diseases, soil health, and treatment remedies. Responses are beautifully rendered with markdown styling (**Markwon**) and support multiple regional languages.
*   **Market Pricing & Analytics**: 
    Provides visual price charts and trends for agricultural commodities using **MPAndroidChart**, fetching live market rates from Open Government Data portals.
*   **Localized Weather Forecasts**: 
    Integrates weather forecasting to help farmers schedule planting, watering, and pesticide application.
*   **Agricultural News Feed**: 
    Keeps farmers up-to-date with the latest government schemes, farming policies, and agricultural news.
*   **Farm History Tracker**: 
    Persists past scans, disease histories, and farm entries locally using **Room Database** to monitor crop health over time.

---

## 🛠️ Technology Stack

*   **Platform**: Android (Native Kotlin, SDK 35)
*   **Architecture**: MVVM, ViewBinding, Shared ViewModels
*   **On-Device Machine Learning**: TensorFlow Lite (CPU, GPU Delegate, SELECT_TF_OPS)
*   **APIs & AI Assistants**: Google Gemini API, Groq Cloud API, Retrofit 2, OkHttp 3 (with logging interceptor)
*   **Database**: Room ORM (SQLite) for history and offline persistence
*   **UI & Visuals**: Material Design 3, MPAndroidChart (for market trends), Glide (image loading), Markwon (markdown parsing)
*   **Hardware Integration**: CameraX Jetpack library for optimized camera controls

---

## 📂 Project Structure & Machine Learning Pipeline

```
├── app/                        # Android application source code
│   ├── src/main/assets/        # Quantized INT8 TensorFlow Lite model & labels
│   └── src/main/java/...       # Kotlin fragments, viewmodels, and utilities
├── convert_to_tflite.py        # Local Python script to convert Keras model to TFLite format
├── colab_convert_to_tflite.py  # Google Colab compatible TFLite quantization script
├── kaggle_notebook.py          # Jupyter/Kaggle notebook script for training EfficientNet-B3
├── kaggle_phase2_continue.py   # Training script for continuing training cycles
├── .gitignore                  # Robust Git ignore configuration
└── README.md                   # Professional project documentation
```

### Model Information
To keep the repository clean and lightweight, the original 197 MB trained Keras weights (`plant_disease_efficientnetb3 (2).keras`) are excluded from the repository commits via `.gitignore`. 
*   The application includes the optimized, compiled target model `app/src/main/assets/plant_disease_int8.tflite` (~13 MB) which runs on-device.
*   If you wish to modify the classifier, you can use `kaggle_notebook.py` to train your model and `convert_to_tflite.py` to perform 8-bit integer post-training quantization.

---

## 🔑 Setup & API Keys Configuration

For security reasons, API keys are **not** committed to the repository. The project uses a Gradle script that reads your keys from a local configuration file and injects them securely at build time.

### Step-by-Step API Setup:

1. In the root directory of the project, create a file named `local.properties` (if it does not already exist).
2. Open `local.properties` and add your custom API keys:

```properties
# API Key for Google Gemini (Advisory Assistant)
GEMINI_API_KEY=your_gemini_api_key

# API Key for Groq API (Alternative AI Assistant)
GROQ_API_KEY=your_groq_api_key

# API Key for Weather updates
WEATHER_API_KEY=your_weather_api_key

# API Key for Government Open Data (Market Prices)
DATA_GOV_API_KEY=your_data_gov_api_key

# API Key for Agricultural News updates
NEWS_API_KEY=your_news_api_key
```

3. Build the project in Android Studio. Gradle will parse these properties and generate `BuildConfig.GEMINI_API_KEY`, etc. dynamically.

---

## 🚀 Getting Started

### Prerequisites
*   Android Studio Ladybug (or newer)
*   JDK 17
*   Android SDK version 35 (Platform tools installed)

### Running the App
1. Clone the repository:
   ```bash
   git clone https://github.com/harshghate9623-web/KriM.git
   ```
2. Open Android Studio and choose **File > Open**, select the cloned repository.
3. Configure `local.properties` as described in the [Setup](#-setup--api-keys-configuration) section above.
4. Sync Gradle files by clicking the **Sync Project with Gradle Files** icon in the toolbar.
5. Connect an Android device (API 26+) or launch an emulator.
6. Click the **Run** button (`Shift + F10`) to build and deploy.

---

## 🤝 Contribution Guidelines

Contributions are welcome! Please follow these standards:
*   **Branching**: Create feature branches from `main` (e.g., `feature/awesome-new-tool`).
*   **Commits**: Write semantic, meaningful commit messages (e.g., `feat: integrate Gemini API for Advisory fragment`).
*   **Formatting**: Ensure standard Kotlin conventions are followed.
