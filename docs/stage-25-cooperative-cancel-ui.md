# Stage 25: cooperative cancellation UI

- Pressing Cancel keeps the screen in its busy state while WorkManager stops the active job.
- The button changes to a disabled "Отмена запрошена…" state to prevent repeated requests.
- The message explains that ONNX inference is synchronous and cancellation is observed at the next coroutine checkpoint, normally after the current tile.
- When WorkManager reports CANCELLED, the screen clears the active-tile clock and confirms cancellation.
- The original input is retained by the worker's cancellation cleanup path.

This is cooperative cancellation, not interruption of a native ONNX call. A pathological tile can therefore delay cancellation. The UI avoids claiming immediate termination.
