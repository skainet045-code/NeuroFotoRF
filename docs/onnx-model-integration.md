# ONNX-модели и загрузчик NeuroФото

## APK-подписанный JSON-каталог (Stage 1)

Файл `app/src/main/assets/models-manifest.json` — единственный runtime-каталог для выбора модели загрузчиком. Его JSON-схема имеет `schemaVersion: 1` и версию каталога; документ входит в APK и не скачивается с сети. Это намеренный барьер доверия: удалённый JSON не может незаметно добавить URL, SHA или переключить бинарный артефакт.

`ModelManifestParser` использует строгий kotlinx.serialization JSON decoder: неизвестные поля, lenient JSON, неверная версия схемы, дублирующиеся ID, плохой SHA-256, некорректный диапазон тензора и небезопасные URL отклоняются. `ModelManifestRepository` читает asset и преобразует только записи со статусом `ACTIVE` и `downloadable: true` в `ModelDefinition`. `ModelDownloadWorker` больше не использует статический каталог для допуска модели к скачиванию. Старые константы `ModelCatalog` сохранены для обратной совместимости UI и ONNX inference; тест сравнивает полный runtime contract с активной JSON-записью.

У каждой записи есть:
- `modelVersion` и закреплённый `revision`;
- `sizeLabel` для UI, `expectedSizeBytes` только при известном точном размере и обязательный `maxBytes`;
- SHA-256 и HTTPS provenance/licence;
- приоритетное `mirrors.primary` и упорядоченный массив `mirrors.fallbacks`;
- контракты input/output tensors: имя, тип элемента, shape, layout, color order и value range;
- статус и причина блокировки кандидатов.

### Зеркала и настройка Object Storage

Для Real-ESRGAN x4plus в manifest Yandex Object Storage присутствует как первичный провайдер, но его `url` задан как JSON `null`, `requiresConfiguration: true`. Владелец пока не передал bucket и object key, поэтому реальный публичный URL нельзя сформировать безопасно. После размещения того же проверенного файла публичная ссылка обычно имеет вид:

```text
https://<bucket>.storage.yandexcloud.net/<key>
```

или

```text
https://storage.yandexcloud.net/<bucket>/<key>
```

Укажи реальную HTTPS object URL в поле primary. URL должен быть публично читаемым без cookie/авторизации, возвращать правильный объект и поддерживать byte-range для эффективного resume. Не используй имя bucket или object key-заглушку в production.

Пока Yandex URL не задан, downloader продолжает использовать текущую рабочую цепочку fallback: закреплённый Hugging Face URL, затем immutable SkillSafe mirror. Поля GitHub Releases и GitFlic Releases зарезервированы как отключённые fallback-слоты (`url: null`); заполнять их можно только после фактической загрузки бинарного файла соответствующего SHA в Releases. URL репозитория исходного кода не является URL ONNX-файла.

### Активные и исследовательские записи

Сейчас downloadable только Real-ESRGAN x4plus. В JSON также описаны Real-ESRGAN general x4v3, LaMa FP32, DDColor-Tiny INT8, GFPGAN v1.4 INT8 и LivePortrait, но все они имеют `status: CANDIDATE`, `downloadable: false` и обязательную причину блокировки. Их presence в каталоге не делает их доступными из UI/Worker.

LivePortrait особенно важно не представлять как один готовый небольшой ONNX: upstream pipeline состоит из нескольких graph components (appearance feature extractor, motion extractor, warping/SPADE generator, stitching). У всего набора пока нет закреплённых ONNX артефактов, единого проверенного размера, SHA и реальных tensor signatures. Указанная в manifest информация о размере кадра 256x256 — только архитектурная подсказка; точные имена и shapes каждого input/output нужно получать из metadata выбранного экспортированного графа. Загружаемым это станет только после выбора/лицензирования всех компонентов и Android smoke test.

## Общая архитектура

Модели не хранятся в APK. APK содержит только статический доверенный каталог: ID модели, имя файла, закреплённые HTTPS URL, SHA-256, лимит размера, лицензионную информацию и контракты ONNX-тензоров.

После явного нажатия пользователя приложение создаёт уникальную WorkManager-задачу. `ModelDownloadWorker` выполняется как foreground CoroutineWorker, показывает уведомление, публикует прогресс и автоматически повторяет временные сетевые ошибки. UI наблюдает WorkInfo и восстанавливает состояние после пересоздания Activity/процесса.

Транспортный `ModelDownloadManager` отвечает за:
- HTTPS и HTTPS-only redirects (до 5 переходов);
- HTTP Range/If-Range и точное подтверждение Content-Range перед докачкой;
- отдельный .part и .resume для каждой модели/зеркала (части разных зеркал не объединяются);
- лимит размера, проверку полного SHA-256 и проверку размера ответа, если сервер сообщил размер;
- атомарную установку с резервным файлом и сохранением предыдущей модели при неудаче.

Путь для установленной модели: `filesDir/models/<fileName>`. Частичные файлы остаются в той же приватной папке. `cacheDir` для постоянных ONNX-весов не используется, потому что Android может очищать кэш.

### Поведение возобновляемой загрузки

| Ответ сервера | Действие |
|---|---|
| HTTP 206 + Content-Range, начинающийся ровно с запрошенного byte offset | Дописать ответ к .part того же зеркала |
| HTTP 200 на запрос с Range | Удалить старый префикс и перезаписать .part целым файлом |
| HTTP 206 с неверным/непарсящимся Content-Range | Отклонить ответ, не публиковать файл |
| HTTP 416 при непустом partial | Удалить устаревший partial и повторить запрос без Range при следующей попытке |
| HTTP 408/425/429/5xx или сетевой IOException | Попробовать следующее зеркало; WorkManager может повторить загрузку |
| SHA-256 mismatch / неожиданный размер / прочая ошибка контракта | Не устанавливать файл; прежняя версия модели остаётся на месте |

Для докачки sidecar-файл должен совпадать с ID модели, SHA-256 и точным URL зеркала. При отсутствии валидатора ETag/Last-Modified итоговая контрольная сумма всё равно обязательна. Каждый мегабайт периодически fsync-ится, а открытый поток синхронизируется и при отмене, чтобы сохранить подтверждённую часть. Любой переход на другое зеркало использует отдельный partial.

Загрузка не стартует автоматически при запуске приложения: пользователь сам выбирает, когда загружать модель и расходовать сетевой трафик. После первого запуска WorkManager сам управляет завершением, повторами и докачкой.

## Runtime Real-ESRGAN на Android

- Tiled inference uses ImageTiler: row-major tiles, edge replication padding, and incoming left/top feathering. Worker memory policy selects 128/192/256px tile inputs with 8px overlap; the general ImageTiler default is 256px with 16px overlap.
- Input pixels are converted to a direct planar RGB NCHW FloatBuffer (float32, [0,1]); model output is read from a flat ORT FloatBuffer and converted to ARGB_8888. No nested per-row Java tensor arrays are materialized.
- One padded tile is inferred at a time. Input OnnxTensor and OrtSession.Result are closed with use; tile bitmaps are recycled by the processor. The selected OrtSession remains open only for the single photo job and is closed by PhotoEnhancementWorker finally.
- Real-ESRGAN provider attempts are sequential: NNAPI on Android API 27+, XNNPACK, then CPU. Every candidate must pass metadata checks and a real 128×128 smoke inference. If an attempt fails, its session is closed before another is opened. This guarantees no overlapping OrtSession instances during fallback.
- NNAPI/XNNPACK are best-effort execution providers; unsupported operators may be partitioned to CPU, and a successful smoke test is not a performance guarantee. Real-device benchmarking is still required before claiming a speedup.

## LaMa: тайловая обработка больших масок (Stage 3 follow-up)

Ручная маска ограничивает область обработки. Если её bounding box больше 512×512, область разбивается на тайлы 512×512 с перекрытием 64 px; последний тайл на каждой оси привязывается к границе области, чтобы не оставить необработанную полосу.

Каждый тайл последовательно проходит через одну и ту же открытую LaMa `OrtSession`. Результат тайла записывается во временный файл в app cache. После инференса отдельный проход собирает результат по строкам: для перекрытий применяется взвешенное усреднение по расстоянию до внутренних краёв тайла, а исходная мягкая alpha-маска определяет, насколько менять каждый пиксель. Так не требуется держать все выходные тайлы или полноразмерные RGB-суммы в RAM.

Временный файл удаляется в `finally`; перед началом проверяется доступное место в cache. Входные ONNX-тензоры и результаты закрываются через `use`, временные Bitmap каждого тайла освобождаются после подготовки тензоров. LaMa-сессия закрывается в Worker до открытия Real-ESRGAN.

Это реализация алгоритма, а не подтверждение качества модели: LaMa остаётся `CANDIDATE` и заблокирована для загрузки. Точный ONNX export должен пройти проверку операторов Android ONNX Runtime, пиковой памяти, времени выполнения и визуального качества на реальных устройствах. CI без физического Android-тестирования не подтверждает эти свойства.

## Каталог моделей

Состояние на 25 декабря 2026 года. Важное различие: модельная карточка с Apache/BSD для файлов не автоматически решает права на тренировочный датасет или сторонние включённые компоненты. Кандидаты ниже — исследовательский shortlist, а не статус коммерческого допуска. **В active ModelCatalog зарегистрирована только Real-ESRGAN x4plus.**

### 1. Real-ESRGAN x4plus — active

- Роль: универсальное увеличение разрешения x4; не является inpainting и не восстанавливает отсутствующие фрагменты.
- ONNX artifact: около 63,95 MB; opset 17; RRDBNet, 23 блока.
- Путь в каталоге: `realesrgan-x4plus.onnx`.
- Публичный контракт:
  - Input `input`: float32 `[1, 3, H, W]`, RGB, NCHW, динамические H/W, значения 0..1.
  - Output `output`: float32 `[1, 3, 4H, 4W]`, RGB, NCHW, clamp в 0..1.
- SHA-256: `4851ec156207d271f5328605d0582eeb851e656227da8aca093ced9e60789291`.
- Лицензия весов: BSD-3-Clause; сохранить upstream notice и attribution.
- Основное зеркало: `https://huggingface.co/skillsafe-ai/realesrgan-x4plus/resolve/107475e49b7d46412cc966481efccc3500955801/model.onnx`.
- Резервное immutable-зеркало: `https://models.skillsafe.ai/realesrgan-x4plus@v0.2.5.0/model.onnx`. Каталог SkillSafe указывает тот же SHA-256, что и Hugging Face artifact, и поддержку HTTP Range. Загрузка с этого хоста из CI не проверялась; окончательный контроль — SHA-256 файла на устройстве.
- Источники: [модельная карточка и upstream provenance](https://huggingface.co/skillsafe-ai/realesrgan-x4plus), [карточка второго mirror и его exact SHA](https://skillsafe.ai/models/realesrgan-x4plus-fp32/), [upstream Real-ESRGAN](https://github.com/xinntao/Real-ESRGAN).
- Оба URL закреплены в `ModelCatalog.REAL_ESRGAN_X4PLUS`. После установки приложение проверяет SHA, имена и типы тензоров, размерность, а затем делает небольшой inference smoke test и сразу закрывает сессию.

### 2. Real-ESRGAN general x4v3 — кандидат для бюджетного профиля

- Роль: общее увеличение x4 на основе SRVGGNetCompact.
- FP32 ONNX: 4 866 420 bytes (~4,64 MB), SHA-256 `7b10e80021ec3e0ff35017ae5022791879d93a799b2e201e1010a37510202266`; FP16-веса ONNX: SHA-256 `8dedfc4b8916f2426111561351bbd3c35d674214a3f5bc28190084cd15133a67` (около 2,33 MB). Это конкретный экспорт из карточки MomoApps; альтернативный экспорт SkillSafe имеет другой SHA и отдельное provenance.
- Input `input`: float32 `[1, 3, H, W]`, RGB, NCHW, 0..1.
- Output `output`: float32 `[1, 3, 4H, 4W]`, RGB, NCHW, clamp 0..1.
- BSD-3-Clause; weights основаны на официальном Real-ESRGAN release x4v3.
- Источник: [skillsafe-ai/realesr-general-x4v3](https://huggingface.co/skillsafe-ai/realesr-general-x4v3).
- Решение: не активировать в приложении до проверки совместимости с текущим Android ORT 1.20.0, замера качества/времени/памяти на реальных Android-устройствах. Встроенный текущий tiled compositor и модельный smoke test должны подтвердить scale 4.

### 3. LaMa FP32 — кандидат для ручного inpainting, не лёгкая модель

- Размер `lama_fp32.onnx`: около 208 MB. Вход фиксирован 512×512, кроме batch axis.
- Inputs:
  - `image`: float32 `[1, 3, 512, 512]`, RGB, значения 0..1 (исходные байты делить на 255).
  - `mask`: float32 `[1, 1, 512, 512]`, 1 означает закрасить/восстановить, 0 означает сохранить.
- Output:
  - `output`: float32 `[1, 3, 512, 512]`, RGB уже в диапазоне 0..255; повторно умножать на 255 нельзя.
- ONNX model/export заявлены Apache-2.0; обучение — Places2, для которого требуется атрибуция CC-BY-4.0.
- Источник и контракт: [sapienkit/LaMa-ONNX](https://huggingface.co/sapienkit/LaMa-ONNX).
- Ограничение: LaMa заполняет переданную пользователем маску; сама по себе модель не обнаруживает царапины/трещины. Нужно проверить поддержку Fourier/DFT graph nodes и память на Android ORT. С размером 208 MB эту модель нельзя называть лёгкой.

### 4. DDColor-Tiny INT8 — кандидат для колоризации

- Файл `ddcolor-paper-tiny-int8.onnx`: 56 619 279 bytes (~56,6 MB), SHA-256 `29f3a5f5f794959faebaf034a142c34712833623f9ce672f6ef8f0a8ae8e5f5a`; weight-only per-channel INT8, I/O и compute остаются FP32.
- Input `input`: float32 `[1, 3, 512, 512]`, RGB, 0..1. Перед подачей: resize до 512×512, grayscale как CIE Lab L, a=b=0, затем L-признак реплицировать в RGB.
- Output `output`: float32 `[1, 2, 512, 512]`, два канала Lab a/b, примерно −128..127; resize a/b к оригиналу и соединить с исходной полноразмерной L перед обратным Lab→RGB.
- Карточка заявляет Apache-2.0 для кода/весов, но training data — ImageNet с ограничениями non-commercial research/education. Правовой перенос ограничений датасета на веса не определён; не активировать для коммерческой публикации, пока не будет юридического заключения или коммерчески очищенного источника весов.
- Источник: [momoapps/optimix-models](https://huggingface.co/momoapps/optimix-models), разделы I/O contracts и ImageNet training-data note.

### 5. GFPGAN v1.4 INT8 — кандидат для лиц

- Файл `gfpgan-v1.4-int8.onnx`: 85 567 123 bytes (~85,6 MB), SHA-256 `9771b4b4eb9568d4458bbee4ebb59ef9380827a6f91a5814603b08bf356db91b`; weight-only INT8, FP32 I/O.
- Input `input`: float32 `[1, 3, 512, 512]`, RGB, диапазон −1..1, один предварительно выровненный face crop.
- Output `output`: float32 `[1, 3, 512, 512]`, RGB, диапазон −1..1.
- Перед запуском требуется face detection + landmarks/alignment; model не ищет лица и не вклеивает восстановленный crop в кадр.
- Код/веса заявлены Apache-2.0, но модель обучена на FFHQ, dataset compilation имеет non-commercial ограничения. Правовой перенос на обученные веса не определён; не активировать в коммерческой версии без юридической оценки или альтернативных прав.
- Источник: [momoapps/optimix-models](https://huggingface.co/momoapps/optimix-models), разделы GFPGAN contract и FFHQ training-data note. Альтернативный FP16 export около 170 MB: [sidkonduru/gfpgan-v1.4-onnx](https://huggingface.co/sidkonduru/gfpgan-v1.4-onnx).

### Детектор повреждений

Проверенный лёгкий ONNX-артефакт с коммерчески ясной лицензией, который действительно распознаёт именно царапины, разрывы, заломы и потерянные куски старых фото, пока не выбран. Object segmentation / salient-object matte не являются детектором повреждения фотобумаги. На первом inpainting этапе маску создаёт пользователь кистью; автоматический детектор добавляется только после отдельной валидации модели и датасета.

## ONNX Runtime, ускорение и строгая память

Проект использует `com.microsoft.onnxruntime:onnxruntime-android:1.20.0`.

- CPU — гарантированный fallback без регистрации EP.
- Android NNAPI доступен через `OrtSession.SessionOptions.addNnapi()`.
- XNNPACK Java API в используемой версии доступен через `addXnnpack(Map<String, String>)`; бинарная поставка должна включать соответствующий provider. Наличие Java-метода не гарантирует поддержку конкретного оператора или чипсета.
- Для каждой модели задаётся собственный allow-list EP на основании операторов графа и mobile-конверсионной проверки. Затем каждый разрешённый provider проверяется открытием сессии и inference smoke test на том же Android устройстве. Если проверка ускорителя не проходит, сессия полностью закрывается перед открытием следующего варианта. CPU остаётся универсальным fallback. Модельная карточка DDColor отдельно рекомендует CPU EP для mobile; для DDColor не следует без измерений навязывать NNAPI/XNNPACK.
- При ошибке создания/первого inference сессия и SessionOptions закрываются полностью до следующей попытки. Сессии не держатся одновременно.
- Один этап pipeline владеет одной OrtSession. До открытия следующей модели закрываются текущая сессия, RunOptions, input/output tensors/results и временные Bitmaps. Cleanup выполняется в `finally`.
- Загрузчик моделей не создаёт OrtSession и не выделяет Bitmap/тензоры для инференса.
- Для больших фотографий память ограничивается поэтапной обработкой Worker + ImageTiler; нельзя материализовать весь 4× результат в heap без pixel budget. Это будет реализовано на этапе 2.

## Архитектура пакетов

```
com.neurofotorf
  image/
    PhotoEnhancementWorker.kt       # обработка фото (уже есть)
    ImageTiler / TiledOnnxProcessor  # этап 2
  model/
    ModelCatalog.kt                 # compatibility facade for runtime constants
    ModelManifest.kt                # typed strict JSON schema/parser
    ModelManifestRepository.kt      # APK asset + downloadable model resolution
    ModelDownloadManager.kt         # HTTPS / resume / SHA-256 / atomic install
    ModelDownloadWorker.kt          # foreground WorkManager job
    RealEsrganModel.kt               # текущая валидация/inference adapter
  restoration/                      # этапы 3–5
    inpainting/
    color/
    face/
    pipeline/
```

## Приёмка этапа 1

- Весов ONNX нет в APK и репозитории исходников.
- Каталог содержит только модели с закреплёнными метаданными; пока active только x4plus.
- Загрузка инициируется пользователем, выполняется в WorkManager foreground worker и сохраняется в filesDir/models.
- Прогресс и возможность отмены восстанавливаются из WorkInfo.
- HTTP Range принимается только при корректном Content-Range; частичные данные разных зеркал не объединяются.
- Полный SHA-256 совпадает до установки; старый файл сохраняется при ошибке.
- APK asset manifest является runtime source-of-truth; только ACTIVE+downloadable модели могут попасть в Worker.
- Размерные проверки выполняются без Long overflow; Yandex/GitHub/GitFlic URL не подменяются вымышленными адресами.
- Unit tests покрывают парсер Content-Range и стратегию append/restart/reject.
- CI выполняет debug build, unit tests и lint. Физические Android-устройства требуются отдельно для подтверждения NNAPI/XNNPACK, provider fallback, времени и памяти.


## Stage 2 — Real-ESRGAN tiled inference

### Data path

1. `ImageTiler` creates deterministic row-major tile rectangles with a configurable overlap (worker currently uses 8 px).
2. Edge tiles are padded by repeating the final row/column so the ONNX graph always receives a fixed square tensor.
3. `RgbNchwTensor` converts ARGB_8888 to a direct float32 RGB planar NCHW buffer in [0,1].
4. `OnnxTileInference` runs one tile through the validated Real-ESRGAN session, checks float32 output shape and converts NCHW RGB back to ARGB_8888.
5. The compositor crops padding, feather-blends incoming left/top overlap edges and places each tile into the final bitmap.
6. Each input/output/intermediate tile bitmap and ONNX tensor/result is released in a `finally`/ `use` scope. The Worker owns the single session and closes it after the job; no second model session is opened during tile processing.

### Provider fallback and tensor contract

`RealEsrganModel.open` tries NNAPI (Android 8.1+), XNNPACK, then CPU. Each candidate session is checked against the graph metadata and a smoke inference. If validation fails, `OrtSessionProviderFallback` closes that candidate before opening the next provider. A successfully opened session is returned to the Worker and closed there.

Input contract: `input: float32[1,3,H,W]`, RGB, NCHW, normalized [0,1]. Output contract: `output: float32[1,3,4H,4W]`, RGB, NCHW, normalized [0,1]. The exported model must support the configured dynamic tile dimensions; metadata and smoke inference are checked before activation.

### Important memory/output limitation

Tiling bounds the model's per-inference activation memory, but it does not by itself make a 50 MP ×4 output fit into one Android `Bitmap`. The current app still assembles a single ARGB_8888 output bitmap with a heap-class-derived pixel budget. `TiledOutputSize` may therefore resample the native x4 tile results before assembly. The Worker now reports both model scale and actual final output scale/dimensions; UI no longer claims the saved file is x4 when it has been reduced to fit the memory budget.

The photo picker currently decodes to a maximum longest dimension of 4096 px before processing. Thus this implementation is a memory-bounded tiled inference path, not yet a full-resolution streaming 50 MP → 200 MP/800 MP export pipeline. Do not market it as lossless full-resolution x4 for every input size. A future streaming encoder/output container is needed to preserve full x4 at those sizes without allocating a giant bitmap.
