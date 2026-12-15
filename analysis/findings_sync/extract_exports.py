"""Writes the markdown exports of the findings documents (Claude Docs export tool results, base64) found in the Claude Code session
transcripts to the local findings folder. Usage: extract_exports.py out_dir [transcript_dir]. The newest export of each document wins.
Each document goes to out_dir/<folder>/<file>.md as mapped in DOCS (doc slug -> folder, file); unknown docs go to out_dir/other."""
import base64, glob, json, os, sys

LINKS = {
    '3ac33a06-565a-4d29-88bb-2b662d52551b': ('Findings: Tracer single filament', 'https://claude.ai/artifact/8Fs3nvnFtcemeH3bnZzpTL'),
    'f24de396-edbc-4707-840d-17cec8cfdc7c': ('Findings: Tracer multiple filaments (M1-M6)', 'https://claude.ai/artifact/WvQSmg4Sd6VnsQV6vs4C9h'),
    'f87cc14a-0bae-4779-90ea-5a713841875d': ('Findings: multi filament resolver (R1-R7)', 'https://claude.ai/artifact/Xggu6upqNQEeSQodoUV2iY'),
    '70a06def-e5a4-4c45-abf6-33490d92bac8': ('Findings: one-click tracing on real data (D0-D6)', 'https://claude.ai/artifact/EueF13411E1kEvUqQX54Xq'),
    '64cbbe56-09ea-44f6-a81d-155337887893': ('One-click tracing: design review and simplification plan', 'https://claude.ai/artifact/DSuiLPNRKzr9RxH4fFfEQz'),
    '6a94182f-eb81-4b84-8bf2-f98e251cc773': ('Plan: gaps in one-click tracing (G0-G4)', 'https://claude.ai/artifact/EAKpY2hnKTw4FHVmTPjL3c'),
}

DOCS = {
    '3ac33a06-565a-4d29-88bb-2b662d52551b': ('01_single_filament', 'Findings_tracer_single_filament'),
    'f24de396-edbc-4707-840d-17cec8cfdc7c': ('02_multiple_filaments', 'Findings_tracer_multiple_filaments'),
    'f87cc14a-0bae-4779-90ea-5a713841875d': ('03_multi_filament_resolver', 'Findings_multi_filament_resolver'),
    '70a06def-e5a4-4c45-abf6-33490d92bac8': ('04_real_data', 'Findings_one_click_real_data'),
    '64cbbe56-09ea-44f6-a81d-155337887893': ('00_design_review', 'Design_review_and_simplification_plan'),
    '6a94182f-eb81-4b84-8bf2-f98e251cc773': ('05_gaps', 'Plan_gaps'),
}


def parse(t):
    """(slug, name, rev, text) of an export result's text, or None"""
    i = t.find('{')
    if i < 0 or 'bytes_b64' not in t:
        return None
    try:
        r = json.loads(t[i:])
    except ValueError:
        return None
    d = r.get('data', {})
    if d.get('format') != 'markdown' or 'bytes_b64' not in d:
        return None
    return r.get('frame', {}).get('slug', ''), d.get('name', ''), r.get('rev'), base64.b64decode(d['bytes_b64']).decode('utf-8')


def results(tdir):
    """(timestamp, slug, name, rev, text) of every export result in the transcripts, and in the results too large for them (saved
    whole to tool-results/*.txt)"""
    import datetime
    for f in glob.glob(os.path.join(tdir, '**', 'tool-results', '*.txt'), recursive=True):
        p = parse(open(f, errors='replace').read())
        if p:
            ts = datetime.datetime.utcfromtimestamp(os.path.getmtime(f)).strftime('%Y-%m-%dT%H:%M:%S.000Z')
            yield (ts,) + p
    for f in glob.glob(os.path.join(tdir, '**', '*.jsonl'), recursive=True):
        for line in open(f, errors='replace'):
            if 'bytes_b64' not in line:
                continue
            try:
                rec = json.loads(line)
            except ValueError:
                continue
            msg = rec.get('message', {})
            for c in msg.get('content', []) if isinstance(msg.get('content'), list) else []:
                if c.get('type') != 'tool_result':
                    continue
                parts = c.get('content')
                texts = [p.get('text', '') for p in parts] if isinstance(parts, list) else [parts or '']
                for t in texts:
                    p = parse(t)
                    if p:
                        yield (rec.get('timestamp', ''),) + p


out = sys.argv[1]
tdir = sys.argv[2] if len(sys.argv) > 2 else os.path.expanduser('~/.claude/projects/-home-eugene-workspace-BigTrace')
newest = {}
synced = {}
for ts, slug, name, rev, text in results(tdir):
    k = (slug, name)
    if k not in newest or ts > newest[k][0]:
        newest[k] = (ts, rev, text)
for (slug, name), (ts, rev, text) in sorted(newest.items()):
    folder, base = DOCS.get(slug, ('other', os.path.splitext(name)[0].replace(' ', '_')))
    tab = os.path.splitext(name)[0]
    os.makedirs(os.path.join(out, folder), exist_ok=True)
    fn = os.path.join(out, folder, base + '.md')
    if slug == '64cbbe56-09ea-44f6-a81d-155337887893' and 'Rebuild' in name:
        fn = os.path.join(out, folder, 'Rebuild_plan.md')
    open(fn, 'w').write(text)
    synced[fn] = (slug, rev, ts)
    print(f'{fn}: rev {rev}, exported {ts}, {len(text)} chars')

#the index: every document, its folder, link and the revision of the local copy (also the ones not synced this time, from the old index)
idx = os.path.join(out, 'README.md')
rows = {}
if os.path.exists(idx):
    for line in open(idx):
        c = [x.strip() for x in line.strip().strip('|').split('|')]
        if len(c) == 4 and c[0].startswith('['):
            rows[c[1]] = c
for fn, (slug, rev, ts) in synced.items():
    title, url = LINKS.get(slug, (os.path.basename(fn), ''))
    rel = os.path.relpath(fn, out)
    rows[rel] = [f'[{title}]({url})', rel, str(rev), ts[:16].replace('T', ' ') + ' UTC']
with open(idx, 'w') as w:
    w.write('# BigTrace one-click tracing: findings and plans\n\n'
            'Local copies (markdown) of the findings and planning documents on claude.ai, branch remakeOC. The documents on claude.ai\n'
            'are the originals; these copies are refreshed from them after every change (analysis/findings_sync/extract_exports.py in\n'
            'the BigTrace repository). Figures the text names are copied to each folder\'s figures/ when found under analysis/oneclick.\n\n'
            '| Document | Local copy | Revision | Synced |\n| --- | --- | --- | --- |\n')
    for rel in sorted(rows):
        w.write('| ' + ' | '.join(rows[rel]) + ' |\n')
print('index', idx, len(rows), 'documents')

#the figures each document names (PNG files made by the scripts under analysis/oneclick), copied to <folder>/figures
import re, shutil
repo = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'oneclick')
pngs = {}
for p in glob.glob(os.path.join(repo, '**', '*.png'), recursive=True):
    pngs.setdefault(os.path.splitext(os.path.basename(p))[0], []).append(p)
for md in glob.glob(os.path.join(out, '*', '*.md')):
    toks = set(re.findall(r'[A-Za-z0-9_.\-]+', open(md).read().replace('\\_', '_')))
    toks |= {t.rstrip('.') for t in toks}  #a name that ends a sentence
    for n, ps in sorted(pngs.items()):
        if n in toks or n + '.png' in toks:
            src = max(ps, key=os.path.getmtime)
            dst = os.path.join(os.path.dirname(md), 'figures', n + '.png')
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            if not os.path.exists(dst) or os.path.getmtime(src) > os.path.getmtime(dst):
                shutil.copy2(src, dst)
                print('figure', os.path.relpath(dst, out), 'from', os.path.relpath(src, repo))
