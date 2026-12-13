"""Reads every picture in /imgs with Tesseract (Portuguese) and keeps the text, the time and the
peak memory of each: docker run --cpus 1 with /imgs and /out mounted, on an image with tesseract-ocr
and tesseract-ocr-data-por."""
import glob, json, os, subprocess, time

results = {}
for path in sorted(glob.glob('/imgs/*')):
    start = time.time()
    process = subprocess.Popen(['tesseract', path, 'stdout', '-l', 'por'],
                               stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    text = process.stdout.read()
    _, _, usage = os.wait4(process.pid, 0)
    results[os.path.basename(path)] = {'text': text.decode('utf-8', 'replace'),
                                       's': time.time() - start,
                                       'rssMB': usage.ru_maxrss / 1024}
json.dump(results, open('/out/tesseract.json', 'w'), ensure_ascii=False)
