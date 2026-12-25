# Архитектура каталога и загрузки ONNX-моделей

Дата: 2026-12-25  
Проект: NeuroФотоRF  
Этап: 1 из 5

## Цель и scope

Создать расширяемый офлайн-каталог моделей и безопасную загрузку больших ONNX-весов в приватный каталог приложения. APK хранит только доверенные метаданные и проверенный код, но не сами веса. Загрузка должна переживать закрытие Activity, перезапуск процесса, потерю сети и явную отмену.

Этап 1 включает каталог, resumable downloader, foreground CoroutineWorker, экран загрузки/отмены, тесты и документацию. Inference новых моделей, тайлинг и restoration pipeline остаются следующими этапами.

## Основные решения

1. **Доверенный встроенный каталог вместо удалённого manifest.** ID, revision, URL, SHA-256, лимит размера, license/provenance и tensor contract меняются только вместе с приложением. Это исключает удалённую подмену адреса/хеша. Подписанный manifest можно рассмотреть позднее, если понадобится добавлять модели без выпуска новой версии.
2. **WorkManager вместо coroutine scope Activity.** ModelDownloadWorker владеет сетевой задачей, уведомлением foreground service, прогрессом, отменой и повторами. Compose только enqueue/cancel и наблюдает WorkInfo.
3. **Отдельный транспортный ModelDownloadManager.** Код не знает об Activity или ONNX inference. Он выполняет HTTPS, redirects, Range/If-Range, mirror failover, checksum и атомарную установку.
4. **Явное действие пользователя.** Никакой крупный файл не скачивается автоматически при запуске приложения. Пользователь инициирует первую загрузку; последующие повторы и докачка автоматизированы.
5. **Приватный постоянный storage.** Модели и partial files хранятся в filesDir/models, не в очищаемом cacheDir.
6. **Одна ONNX-сессия в inference pipeline.** Загрузчик не открывает OrtSession. При переходе между будущими pipeline-модулями предыдущие сессии, тензоры, результаты и Bitmap освобождаются до открытия следующей модели.

## Сетевой протокол и целостность

- Разрешён только HTTPS; каждый redirect повторно проверяется и не может перевести загрузку на HTTP.
- Для каждого URL зеркала создаётся свой .part и .resume, чтобы никогда не дописывать в один файл байты от двух разных источников.
- В sidecar фиксируются model ID, SHA-256, точный source URL и ETag/Last-Modified, если сервер их предоставляет.
- Продолжение запрашивается через Range: bytes=<offset>-; при наличии валидатора передаётся If-Range.
- HTTP 206 принимается только если Content-Range начинается с точного offset.
- Если сервер вместо диапазона отвечает 200, partial очищается и тело записывается с нуля.
- Неверный Content-Range / несовпадение валидатора не приводит к append; partial удаляется, следующая попытка может начать с нуля.
- 408/425/429/5xx и сетевые IOException считаются временными; WorkManager использует exponential backoff. Ошибка checksum или неподдерживаемая модель — постоянная ошибка, не следует безусловно повторять загрузку.
- Тело ограничено per-model maxBytes; при известной длине проверяется Content-Length/Content-Range.
- SHA-256 вычисляется по полному файлу с возможностью проверить отмену между блоками.
- Установка делается в том же каталоге: прежний файл сначала переносится в backup, затем временный файл перемещается на конечное имя. При ошибке старый файл восстанавливается.
- Существующая установленная модель не заменяется частичным или checksum-invalid файлом.

## Текущая активная модель

### Real-ESRGAN x4plus

- Artifact: model.onnx, примерно 63.95 MB, opset 17, RRDBNet 23 blocks.
- Registry filename: realesrgan-x4plus.onnx.
- Pinned revision: 107475e49b7d46412cc966481efccc3500955801.
- SHA-256: 4851ec156207d271f5328605d0582eeb851e656227da8aca093ced9e60789291.
- Input: input, float32 [1, 3, H, W], RGB NCHW, динамические H/W, 0..1.
- Output: output, float32 [1, 3, 4H, 4W], RGB NCHW, clamp 0..1.
- Weights licence: BSD-3-Clause; сохранять attribution и license notice.
- Primary artifact: https://huggingface.co/skillsafe-ai/realesrgan-x4plus/resolve/107475e49b7d46412cc966481efccc3500955801/model.onnx
- Secondary immutable mirror: https://models.skillsafe.ai/realesrgan-x4plus@v0.2.5.0/model.onnx. The provider catalogue lists the same SHA-256 as the Hugging Face artifact and says Range requests are supported. Live download from this host was not tested in this environment; device-side full SHA-256 verification remains mandatory.
- В active ModelCatalog добавлена только эта модель, потому что её контракт и smoke-test уже встроены в существующий Android path. В каталоге закреплены оба HTTPS-источника; менеджер использует отдельный partial/resume-файл на каждый URL и не объединяет их байты.

## Shortlist на будущие этапы (не active)

Это кандидаты, а не обещание включения в коммерческий APK. Перед регистрацией каждый файл должен быть закреплён по revision/SHA и проверен на Android ORT 1.20.0, реальных устройствах и в лицензионном review.

### Real-ESRGAN general x4v3 (SRVGGNetCompact)

- FP32 ONNX: 4,866,420 bytes (~4.64 MB), SHA-256 `7b10e80021ec3e0ff35017ae5022791879d93a799b2e201e1010a37510202266`.
- FP16-weights ONNX: около 2.33 MB; SHA-256 `8dedfc4b8916f2426111561351bbd3c35d674214a3f5bc28190084cd15133a67`.
- Input input: float32 [1, 3, H, W], RGB NCHW, dynamic H/W, 0..1.
- Output output: float32 [1, 3, 4H, 4W], RGB NCHW, clamp 0..1.
- Weights BSD-3-Clause.
- Source/provenance: https://huggingface.co/skillsafe-ai/realesr-general-x4v3
- Лучший кандидат на лёгкий базовый upscaler; не выбирать без Android quality/performance/memory comparison.

### LaMa FP32 (inpainting)

- lama_fp32.onnx, около 208 MB, SHA-256 `1faef5301d78db7dda502fe59966957ec4b79dd64e16f03ed96913c7a4eb68d6`, фиксированные 512×512.
- Input image: float32 [1, 3, 512, 512], RGB, normalise bytes /255.
- Input mask: float32 [1, 1, 512, 512], 1 = восстановить/закрасить, 0 = сохранить.
- Output output: float32 [1, 3, 512, 512], RGB уже 0..255.
- ONNX export/model Apache-2.0; обучена на Places2, указать attribution по CC-BY-4.0.
- Source/contract: https://huggingface.co/sapienkit/LaMa-ONNX
- Это не лёгкая модель и не detector. Без маски не определяет царапины; на этапе 3 на старте пользователь задаёт её кистью. Отдельно проверить Fourier/DFT ops, NNAPI/XNNPACK поддержку и пиковую память на Android.

### DDColor-Tiny INT8

- ddcolor-paper-tiny-int8.onnx, 56,619,279 bytes (~56.6 MB), SHA-256 `29f3a5f5f794959faebaf034a142c34712833623f9ce672f6ef8f0a8ae8e5f5a`; weight-only per-channel INT8, но I/O и compute остаются float32.
- Input input: float32 [1, 3, 512, 512], RGB 0..1; preprocessing: resize 512×512, Lab L при a=b=0, L grayscale replicated to RGB.
- Output output: float32 [1, 2, 512, 512], Lab a/b примерно −128..127; resize ab к оригиналу, объединить с исходным L и преобразовать Lab в RGB.
- Код/веса заявлены Apache-2.0, но training data ImageNet имеют ограничения non-commercial research/education. Правовой статус переноса этих ограничений на веса не определён; не включать в коммерческую сборку без правовой оценки или коммерчески очищенного аналога.
- Source: https://huggingface.co/momoapps/optimix-models

### GFPGAN v1.4 INT8

- gfpgan-v1.4-int8.onnx, 85,567,123 bytes (~85.6 MB), SHA-256 `9771b4b4eb9568d4458bbee4ebb59ef9380827a6f91a5814603b08bf356db91b`; weight-only INT8 / FP32 I/O.
- Input input: float32 [1, 3, 512, 512], aligned RGB face crop, −1..1.
- Output output: float32 [1, 3, 512, 512], RGB, −1..1.
- До inference нужен face detector + landmarks/alignment; после нужен masked feather/seamless blend обратно в original.
- Код/веса Apache-2.0 по карточке, но FFHQ training data имеют non-commercial ограничения. Правовой перенос на веса неоднозначен; не активировать в коммерческой версии без legal review/альтернативных прав.
- Source: https://huggingface.co/momoapps/optimix-models
- FP16 альтернатива примерно 170 MB: https://huggingface.co/sidkonduru/gfpgan-v1.4-onnx

### Автодетекция дефектов

Проверенная малогабаритная модель ONNX, конкретно распознающая разрывы/царапины/заломы/утраченные фрагменты старой фотобумаги и имеющая ясно подтверждённые коммерческие права, не выбрана. Сегментация объектов или salient-object mask не эквивалентна обнаружению повреждений фотографии. Автоматический detector требует отдельного датасета повреждений и валидации; не выдавать кисть или универсальную сегментацию за автоматическое восстановление.

## ONNX Runtime и hardware providers

Проект использует ONNX Runtime Android 1.20.0. В Java API этой версии присутствуют SessionOptions.addNnapi() и SessionOptions.addXnnpack(Map<String,String>); наличие вызова в API не гарантирует, что все native provider binaries/operators доступны в конкретном AAR и на каждом chipset. До выбора provider обязателен тест на реальном устройстве.

Политика следующих inference stages:
1. Для каждой модели определить allow-list EP по её операторам и результатам mobile validation.
2. Открыть сессию с первым разрешённым provider, выполнить metadata validation и smoke inference.
3. При ошибке полностью закрыть сессию и SessionOptions, затем открывать fallback provider.
4. CPU остаётся универсальным fallback. Модельная карточка DDColor отдельно рекомендует CPU EP для mobile; не принуждать NNAPI/XNNPACK без замеров на устройствах.
5. Одновременно существует максимум одна OrtSession. На границе этапов закрываются все tensors, RunOptions, results, промежуточные bitmaps и сессия в finally.

Загрузчик модели не создаёт ни одну OrtSession.

## Package structure

- model/ModelCatalog.kt: проверенный APK-pinned каталог.
- model/ModelDownloadManager.kt: HTTPS/Range/checksum/atomic install.
- model/ModelDownloadWorker.kt: foreground CoroutineWorker.
- image/PhotoEnhancementWorker.kt: существующий фото worker.
- image/ImageTiler / TiledOnnxProcessor: этап 2.
- restoration/inpainting, restoration/color, restoration/face, restoration/pipeline: будущие этапы 3–5.

## Критерии приёмки этапа 1

- Только модели из доверенного каталога; сейчас active только Real-ESRGAN x4plus.
- В APK нет крупных model weights.
- Загрузка стартует по действию пользователя, выполняется в Worker и сохраняется в filesDir/models.
- Compose получает прогресс/состояние из WorkInfo и может отменить задачу.
- Range append происходит только при правильном offset/Content-Range и том же зеркале.
- Неверный SHA/размер не публикует файл и не портит ранее установленную модель.
- Unit tests покрывают Content-Range, resume, restart on HTTP 200, checksum mismatch и model metadata.
- CI собирает debug APK, выполняет unit tests и lint.
- Физические Android-устройства нужны отдельно для проверки фактической докачки на реальном CDN, NNAPI/XNNPACK, времени, памяти и качества.

## Вне этапа 1

ImageTiler, обработка LaMa, Canvas mask brush, автоматический damage detection, DDColor/GFPGAN runtime, последовательный multi-model RestorationPipelineWorker и экран до/после. Они останутся для этапов 2–5.
