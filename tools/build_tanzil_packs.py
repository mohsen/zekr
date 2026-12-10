#!/usr/bin/env python3
"""Download Tanzil translations and build Zekr translation packs."""
import argparse
import concurrent.futures
import html
import re
import sys
import time
import urllib.request
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
URL = 'https://tanzil.net/trans/'
RTL = {'ar', 'dv', 'fa', 'ps', 'sd', 'ug', 'ur', 'ku'}


def fetch(url):
    for attempt in range(3):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'Zekr translation pack builder/1.0'}), timeout=60) as response:
                return response.read()
        except Exception:
            if attempt == 2:
                raise
            time.sleep(2 ** attempt)


def catalogue(page):
    pattern = r'<tr><td><i class="([a-z]+) flag"></i>(.*?)</lang><td>(.*?)</name><td>(.*?)</td><td><a href="/trans/([a-z0-9.]+)"'
    for country, language, name, author, identifier in re.findall(pattern, page):
        clean = lambda s: html.unescape(re.sub(r'<[^>]*>', '', s)).strip()
        yield identifier, country.upper(), clean(language), clean(name), clean(author.split('&nbsp;')[0])


def prop(s):
    return s.replace('\\', '\\\\').replace('\n', ' ').replace('\r', ' ').replace(',', '\\,')


def build(item, expected, out):
    identifier, country, language, name, author = item
    data = fetch(URL + '?transID=' + identifier + '&type=txt-2').decode('utf-8-sig')
    lines = data.split('\n')
    if len(lines) < len(expected) or any(line.strip() and not line.startswith('#') for line in lines[len(expected):]):
        raise ValueError('unexpected content after verse data')
    verses = []
    for line, (sura, aya) in zip(lines, expected):
        parts = line.rstrip('\r').split('|', 2)
        if len(parts) != 3 or parts[0] != str(sura) or parts[1] != str(aya):
            raise ValueError(f'invalid verse at {sura}:{aya}')
        if not parts[2]:
            print(f'WARNING {identifier}: source has an empty verse at {sura}:{aya}', flush=True)
        verses.append(parts[2])
    if not verses[-1]:
        raise ValueError('final verse is empty; Java split would discard it')
    lang = identifier.split('.')[0]
    filename = identifier + '.txt'
    desc = (f'version = 1.0\nid = {identifier}\nname = {prop(author)}\n'
            f'localizedName = {prop(name)}\nlanguage = {lang}\ncountry = {country}\n'
            f'direction = {"rtl" if lang in RTL else "ltr"}\nencoding = UTF-8\n'
            f'file = {filename}\n')
    attribution = (f'{language}: {name}\nTranslator: {author}\nSource: {URL}\n'
                   'Tanzil provides these translations for non-commercial use only; '
                   'other uses require permission from the translator or publisher.\n')
    path = out / (identifier + '.trans.zip')
    with zipfile.ZipFile(path, 'w', compression=zipfile.ZIP_DEFLATED) as archive:
        archive.writestr('translation.properties', desc.encode('utf-8'))
        archive.writestr(filename, ('\n'.join(verses) + '\n').encode('utf-8'))
        archive.writestr('SOURCE.txt', attribution.encode('utf-8'))
    with zipfile.ZipFile(path) as archive:
        if archive.testzip() is not None:
            raise ValueError('archive integrity check failed')
    return identifier


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=ROOT / 'translation-packs' / 'tanzil')
    parser.add_argument('--workers', type=int, default=3)
    parser.add_argument('--only', nargs='+', help='build only these Tanzil IDs')
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    root = ET.parse(ROOT / 'zekr-core/res/text/metadata/quran-properties.xml').getroot()
    expected = [(int(s.attrib['index']), n) for s in root.findall('./sura-detail/sura')
                for n in range(1, int(s.attrib['ayaCount']) + 1)]
    entries = list(catalogue(fetch(URL).decode('utf-8')))
    if len(entries) < 100 or len(expected) != 6236:
        raise ValueError('Unexpected Tanzil catalogue or Quran metadata')
    if args.only:
        entries = [entry for entry in entries if entry[0] in args.only]
        if len(entries) != len(set(args.only)):
            raise ValueError('one or more requested IDs are not in the catalogue')
    failures = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.workers) as pool:
        futures = {pool.submit(build, item, expected, args.output): item[0] for item in entries}
        for future in concurrent.futures.as_completed(futures):
            identifier = futures[future]
            try:
                future.result()
                print('OK', identifier, flush=True)
            except Exception as exc:
                failures.append(identifier)
                print('FAILED', identifier, str(exc), flush=True)
    print(f'Built {len(entries) - len(failures)}/{len(entries)} packs.', flush=True)
    return bool(failures)


if __name__ == '__main__':
    sys.exit(main())
