# DriveMate maintenance status calculations

The oil-service calculation uses the car's current mileage, the mileage at the last oil change, and the configured oil interval in kilometres. The next due mileage is last oil-change mileage plus the oil interval. Remaining distance is next due mileage minus current mileage.

The oil status is overdue when remaining distance is negative, due_soon when remaining distance is zero through 1,000 km, and ok when more than 1,000 km remain. If the required source values are missing or invalid, the oil status is unknown.

The inspection calculation uses the last inspection timestamp and the inspection interval in months. The due date is calculated by adding the configured number of calendar months to the last inspection date. If the target month has fewer days, the day is clamped to the last valid day of that month.

The inspection status is overdue when the due date is before today, due_soon when 0 through 30 days remain, and ok when more than 30 days remain. If the last inspection timestamp or interval is missing or invalid, the inspection status is unknown.

These are application calculations based on values stored in the car record. They are reminders and estimates, not confirmation that a vehicle has passed an inspection or that maintenance has actually been performed.
