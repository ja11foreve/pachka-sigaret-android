# Звуки и лицензии

Звуки в приложении — реальные записи со свободными лицензиями (Wikimedia Commons и BigSoundBank), конвертированы в PCM 48 кГц стерео 16 бит и обработаны (выровнена громкость, обрезаны, плавные края).

- **Oceanwavescrushing.ogg** — автор Luftrum, лицензия CC BY 3.0 (https://commons.wikimedia.org/wiki/File:Oceanwavescrushing.ogg). Используется для вдоха (`wave_in.pcm`, 4 с, фрагмент 27.3–31.3 с) и выдоха (`wave_out6.pcm`, 6 с, 33.0–39.0 с; `wave_out8.pcm`, 8 с, 39.0–47.0 с).
- **Gong or bell vibrant (short).ogg** — PDSounds / автор stephan, CC0 / public domain (https://commons.wikimedia.org/wiki/File:Gong_or_bell_vibrant_(short).ogg). Гонг (`gong.pcm`, 3.3 с, фрагмент 0.20–3.50 с).
- **SingingBowl1.ogg** — автор BambooBeast, public domain (https://commons.wikimedia.org/wiki/File:SingingBowl1.ogg). Сустейн-чаша (`chord.pcm`, 5.5 с, 0–5.5 с).
- **Strong wind and trees #2** (s1451) — автор Joseph Sardin, BigSoundBank, лицензия CC0 / public domain (https://bigsoundbank.com/strong-wind-and-trees-2-s1451.html). Запись сильного ветра в деревьях (гроза «Miguel», Франция, 2019), 48 кГц стерео. Основа звука «Лес — ветер и листва»: `forest_in.pcm` (4 с, 193–197 с исходника), `forest_out6.pcm` (6 с, 92–98 с), `forest_out8.pcm` (8 с, 363–371 с); нормализация RMS 0.30, мягкое ограничение пиков. Задержка в «Лесу» — тот же гонг и чаша (`gong.pcm`, `chord.pcm`), что и в прибое.
- **Upright Piano KW** — FreePats (https://github.com/freepats/upright-piano-KW), лицензия CC0 1.0. Два варианта подсказок фаз (по 0,7 с, 48 кГц стерео 16 бит): мягкий (по умолчанию) — `C4vL.flac` и `F#3vL.flac` (+полутон → G3) → `piano_in.pcm` (C4) и `piano_out.pcm` (G3): low-pass 3,5 кГц, вход 6 мс, затухание с 0,25 до 0,70 с, RMS обоих 0,17 (пики 0,72 и 0,92), громкость 0,5 от дыхания, ноты C4 на вдохе и G3 на выдохе; громче — `C5vL.flac` и `F#4vL.flac` (+полутон → G4) → `piano_hi_in.pcm` (C5) и `piano_hi_out.pcm` (G4): затухание с 0,30 до 0,70 с, RMS 0,1448 (пики 0,85 и 0,595), громкость 0,6, ноты C5 на вдохе и G4 на выдохе.

CC BY 3.0 требует указать автора (Luftrum) и лицензию — указано здесь и в NOTES.md.

## Графика
- **Gray cat asset pack** — спрайты кота, автор Krystsina Staselovich, лицензия CC BY 4.0 (https://opengameart.org/content/gray-cat-asset-pack). Взяты 7 кадров анимации ходьбы (64×64, `64x64/2d/walk.png`); изменено: серый кот перекрашен в чёрного (светло-кремовая грудка, жёлтые глаза, розовый нос), добавлена светлая обводка 2 px, кадры обрезаны по общему bbox (39×40) и увеличены ×3 (117×120) — `app/src/main/res/drawable-nodpi/cat_walk_01.png` … `cat_walk_07.png`. Кот идёт по волне на экране «Тяга».

## Шрифт
- **Noto Sans** (подмножество: латиница, кириллица, цифры, знаки; Regular / Medium / Bold) — © 2018 The Noto Project Authors, лицензия SIL Open Font License 1.1 (`app/src/main/assets/fonts/OFL.txt`). Встроен в `res/font/` и подключён в теме `Theme.Breath`, чтобы текст выглядел одинаково на всех Android (OPPO, Samsung One UI, Pixel и т.д.).

- **Lora** (подмножество: латиница, кириллица, цифры, пунктуация; Medium 500 / SemiBold 600 для заголовков и таймера экрана «Тяга») — © The Lora Project Authors / Cyreal (Olga Karpushina, Alexei Vanyashin), лицензия SIL Open Font License 1.1 (`app/src/main/assets/fonts/OFL-Lora.txt`). Источник: https://github.com/cyrealtype/Lora-Cyrillic , Google Fonts.
