"""Byte-diff the -Dsyxmp.hashdump files of the host and joiner test homes (first differing dump per section)."""
import glob, os, sys
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
H = os.path.join(root, '.mp-test-home-host', 'songsofsyx', 'logs')
J = os.path.join(root, '.mp-test-home', 'songsofsyx', 'logs')
rec = int(sys.argv[1]) if len(sys.argv) > 1 else 0
seen = set()
for f in sorted(glob.glob(os.path.join(H, 'syxmp-dump-*.bin'))):
    n = os.path.basename(f)
    sec = n.rsplit('-', 1)[0]
    if sec in seen or not os.path.exists(os.path.join(J, n)):
        continue
    a = open(f, 'rb').read(); b = open(os.path.join(J, n), 'rb').read()
    d = [i for i in range(min(len(a), len(b))) if a[i] != b[i]]
    if not d and len(a) == len(b):
        continue
    seen.add(sec)
    cl = []
    for i in d:
        if cl and i - cl[-1][1] < 16: cl[-1][1] = i
        else: cl.append([i, i])
    print(n, len(a), len(b), 'diff bytes', len(d), 'clusters', len(cl))
    print('  offsets', [(c[0], (c[0] % rec) if rec else '') for c in cl[:14]])
    for s, e in cl[:5]:
        print('  H', a[max(0, s - 10):e + 11].hex()); print('  J', b[max(0, s - 10):e + 11].hex())
