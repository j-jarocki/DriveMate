# DriveMate AI agent tools

The backend exposes a fixed allowlist of seven read-only tools. The model cannot select arbitrary Python functions or access arbitrary files.

- get_user_cars: returns the car records included in the validated Android app_data snapshot.
- get_car_details: returns one car selected by its numeric car_id.
- get_car_mileage: returns the current stored mileage for one car.
- get_service_status: calculates oil-service mileage remaining and inspection due date/status when the required source values exist.
- get_trip_history: returns recent trips, newest first; the requested limit is bounded by the backend.
- get_trip_details: returns one trip selected by its numeric trip_id.
- analyze_driving_statistics: calculates aggregate distance, duration, average speed and highest recorded speed from trips whose status is COMPLETED.

Tool arguments are checked against backend-owned schemas. Unknown tool names, unsupported argument fields, invalid types and out-of-range values are rejected. Each tool executes in a separate Python worker process with a hard timeout. A timed-out worker is terminated and waited for.

Tool results are reused if the same read-only tool call is encountered again during provider fallback. Tool logs record the tool name, outcome category and duration, but do not log personal arguments or returned vehicle data.

The assistant must distinguish stored values from derived calculations. It must not invent car or trip information when the app snapshot does not contain it.
