# Stage 19 — live elapsed processing time

- The worker publishes its wall-clock start timestamp in WorkManager progress data.
- The processing screen displays elapsed minutes and seconds alongside tile progress.
- The elapsed clock updates locally once per second; it does not write additional WorkManager progress records.
- This is elapsed time, not an ETA or a device-performance benchmark.

No photo data leaves the device. Physical-device validation is still required.