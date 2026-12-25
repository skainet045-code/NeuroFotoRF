# Stage 17 — workload diagnostics

The processing result now includes a compact workload summary alongside stage timings and the selected ONNX execution provider.

The summary reports:

- decoded source dimensions;
- estimated dimensions passed to tile inference after the output pixel budget is applied;
- final output dimensions;
- number of tiles generated using the worker's tile size and overlap.

The values are diagnostic estimates derived from the same output sizing and tile planner used by the worker. They are not device benchmarks, model latency predictions, or proof that NNAPI executes every operation on an accelerator. Timings remain wall-clock measurements from the actual processing job.

Older WorkManager results without the workload summary continue to display their available timing details. Malformed or incomplete workload fields are ignored.

No photo content or diagnostic summary is uploaded; processing remains local.