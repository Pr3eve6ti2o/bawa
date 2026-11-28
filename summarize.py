import sys, json

for line in sys.stdin:
    line = line.strip()
    if 'MEASURE-' not in line:
        continue
    tag, payload = line.split(' ', 1)
    tag = tag.replace('MEASURE-', '')
    try:
        m = json.loads(payload)
    except Exception as e:
        print(tag, 'PARSE-FAIL', e)
        continue
    btn = m.get('switcherButton') or {}
    fig = m.get('figure') or {}
    print(
        tag,
        '| btn:',
        (btn.get('rect') or {}).get('w'),
        'x',
        (btn.get('rect') or {}).get('h'),
        repr(btn.get('text')),
        '| fig:',
        repr(fig.get('text')),
        'h',
        (fig.get('rect') or {}).get('h'),
        '| badges:',
        m.get('badges'),
        '| addrX:',
        m.get('shortAddrOccurrences'),
        '| gaps:',
        m.get('gapCaptionToButton'),
        m.get('gapButtonToFigure'),
        '| skel:',
        m.get('skeletonPresent'),
        '| docScrollW:',
        m.get('docScrollW'),
    )
