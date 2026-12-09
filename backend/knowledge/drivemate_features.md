# DriveMate application overview

DriveMate is an Android application that helps a driver manage vehicle information and review driving activity. The Android application communicates with a FastAPI backend for AI chat. The Android client does not call Gemini or Ollama directly.

The garage stores the user's cars and their technical information. The application also stores mileage and maintenance-related values for each car. The AI chat receives a bounded snapshot of car and trip data from the app; the backend validates this snapshot and exposes read-only tools to the model.

The driving mode uses Android location services to record a trip. A saved trip can include its car, start and end timestamps, distance, duration, maximum recorded speed and status. Trip history and statistics are based on data stored by the application. An interrupted or in-progress trip should not be presented as a completed trip.

The application has Polish and English language support. The chat request includes a language field so the backend assistant can respond in the selected language.

The AI assistant can explain application features and analyze supplied vehicle or trip data. It must not claim to modify the user's car records or trips: the current backend tools are read-only.
