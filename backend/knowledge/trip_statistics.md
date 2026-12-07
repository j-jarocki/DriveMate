# DriveMate trip history and statistics

A trip record can contain an identifier, car identifier and car name, start and end timestamps, distance in kilometres, duration in milliseconds, maximum recorded speed in kilometres per hour, and a status.

The current aggregate driving statistics tool includes only trips whose status is COMPLETED. It sums distance and duration for those trips. Average speed is calculated as total completed-trip distance divided by total completed-trip duration converted from milliseconds to hours. The highest recorded speed is the maximum maxSpeedKmh value among completed trips.

An interrupted trip is not included in the aggregate completed-trip statistics. An in-progress trip is also excluded. The assistant should not mix these records into completed-trip totals unless the user explicitly asks for a separate count or explanation of those records.

A trip's maximum recorded speed is the highest value stored for that trip; it is not proof of a legally measured or independently calibrated vehicle speed. The assistant should describe it as an application-recorded value.

If no completed trip duration exists, the statistics tool returns an average speed of zero rather than dividing by zero. If there are no completed trips, total distance, duration and highest recorded speed are zero.
