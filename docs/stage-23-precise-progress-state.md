# Stage 23: exact tile progress state

- Every completed tile publishes a WorkManager progress snapshot, even when the integer percentage does not change.
- The snapshot includes the exact completed count, last/average completed-tile durations, and overall fraction.
- When a tile starts, its progress snapshot also carries forward the last completed count and timings so the UI does not briefly reset.
- When a tile finishes, its completion snapshot clears the active-tile number and start timestamp. The live tile clock therefore stops during later encoding/archive stages.
- Foreground notification percentage updates remain throttled to five-percent increments.

Trade-off: WorkManager progress is persisted once per tile. This favors accurate diagnostics; on-device testing should verify that the extra database writes do not measurably slow very small-tile workloads.

CI can validate build, unit tests, and lint. No physical Galaxy A15 performance test has been performed.
