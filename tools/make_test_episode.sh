#!/usr/bin/env bash
# Makes a test episode for the emulator: a 70-second 10-bit H.264 video in MKV and a text with
# a few invented lines.
# Usage: tools/make_test_episode.sh <folder>
set -eu
OUT="$1"
mkdir -p "$OUT/repliki"
VIDEO="$OUT/Episode_01_test.mkv"
if ! ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=1280x720:rate=24" -f lavfi -i "sine=frequency=330:sample_rate=48000" \
    -t 70 -c:v libx264 -profile:v high10 -pix_fmt yuv420p10le -preset veryfast -c:a aac -b:a 96k "$VIDEO"; then
  echo "::warning::this ffmpeg cannot make 10-bit video: an 8-bit one is used"
  ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=1280x720:rate=24" -f lavfi -i "sine=frequency=330:sample_rate=48000" \
    -t 70 -c:v libx264 -pix_fmt yuv420p -preset veryfast -c:a aac -b:a 96k "$VIDEO"
fi
ffprobe -v error -select_streams v:0 -show_entries stream=codec_name,profile,pix_fmt -of csv=p=0 "$VIDEO"
cat > "$OUT/repliki/SEL_01.txt" <<'TXT'
[00:01] надпись: Проверка
[00:03] надпись: Уровень:01
[00:03] надпись: ТЕСТ
[00:06] OP-RU-L: Тестовая строка песни
[00:06] OP-EN-L: Test song line
[00:20] lain_r: Первая тестовая реплика.
[00:23] lain_r: Вторая тестовая реплика, чуть длиннее первой.
[00:26] lain_r: — Вопрос? — Ответ.
[00:50] lain_r: Реплика после долгой паузы.
[00:54] Голос: ГОЛОС ИЗ ТЕСТА
[01:02] lain_r: Последняя реплика.
TXT
ls -la "$OUT" "$OUT/repliki"
