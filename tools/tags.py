"""Change the names in real MP3 and FLAC files, and check that the sound, the cover and other tags survive.
   tags.py CLASSPATH      (needs ffmpeg)"""
import subprocess, sys, json, tempfile, pathlib, os
T = pathlib.Path(tempfile.mkdtemp()); CP = sys.argv[1]
run = lambda *a: subprocess.run(a, capture_output=True, check=True).stdout
ff = lambda *a: run('ffmpeg', '-v', 'error', '-y', *a)
write = lambda a, b, *t: subprocess.run(['java', '-cp', CP, 'io.github.nemesis720.gust.TagRun', str(a), str(b), *t], capture_output=True, text=True).stdout
def info(f):
    d = json.loads(run('ffprobe', '-v', 'error', '-show_format', '-show_streams', '-of', 'json', str(f)))
    return {k.lower(): v for k, v in d['format'].get('tags', {}).items()}, len(d['streams']), d['format']['duration']
sound = lambda f: run('ffmpeg', '-v', 'error', '-i', str(f), '-map', '0:a', '-f', 'md5', '-')
packets = lambda f: run('ffmpeg', '-v', 'error', '-i', str(f), '-map', '0:a', '-c', 'copy', '-f', 'md5', '-')
ff('-f', 'lavfi', '-i', 'testsrc=s=300x300', '-frames:v', '1', str(T/'c.jpg'))
src = ['-f', 'lavfi', '-i', 'sine=f=440:d=3']; cover = ['-i', str(T/'c.jpg'), '-map', '0', '-map', '1', '-disposition:v', 'attached_pic', '-c:v', 'copy']
meta = ['-metadata', 'title=Old', '-metadata', 'artist=Them', '-metadata', 'album=Then', '-metadata', 'genre=Folk', '-metadata', 'track=4/9', '-metadata', 'composer=Someone']
made = []
def make(n, *a): ff(*src, *a, str(T/n)); made.append(n)
make('v23.mp3', *cover, *meta, '-id3v2_version', '3'); make('v24.mp3', *cover, *meta, '-id3v2_version', '4'); make('v1.mp3', *meta, '-write_id3v1', '1')
make('none.mp3', '-id3v2_version', '0', '-write_xing', '0', '-map_metadata', '-1'); make('cover.flac', *cover, *meta); make('hires.flac', '-c:a', 'flac', '-sample_fmt', 's32', '-ar', '96000', *meta)
bad = 0
def check(ok, what):
    global bad
    if not ok: bad += 1; print('FAILED', what)
for n in made:
    a, b, c = T/n, T/('1'+n), T/('2'+n)
    new = ('গান – Señorita', 'अ & B', 'Ab')
    check(write(a, b, *new) == 'ok', n + ' write')
    t0, s0, d0 = info(a); t1, s1, d1 = info(b)
    check((t1.get('title'), t1.get('artist'), t1.get('album')) == new, f'{n} names {t1}')
    check(s0 == s1 and d0 == d1, f'{n} cover and length {s0, s1, d0, d1}')
    check({k: v for k, v in t0.items() if k not in ('title', 'artist', 'album')} == {k: v for k, v in t1.items() if k not in ('title', 'artist', 'album')}, f'{n} other tags {t0} {t1}')
    check(sound(a) == sound(b) and packets(a) == packets(b), n + ' sound')
    check(write(b, c, 'Again', '', '') == 'ok', n + ' second write'); t2 = info(c)[0]
    check(t2.get('title') == 'Again' and 'artist' not in t2 and 'album' not in t2 and packets(a) == packets(c), f'{n} second names {t2}')
for n in ('x.m4a', 'x.ogg', 'x.opus', 'x.wav', 'x.aac'):
    try: ff(*src, *(['-c:a', 'libopus'] if n.endswith('opus') else []), str(T/n))
    except subprocess.CalledProcessError: continue
    check(write(T/n, T/'y', 'a', 'b', 'c').startswith('refused'), n + ' should be refused')
# damaged files must be refused or keep all their sound, never crash into something else
import random; random.seed(1); seen = {}
for n in ('v23.mp3', 'v24.mp3', 'cover.flac'):
    d = bytearray((T/n).read_bytes())
    for k in range(25):
        e = bytearray(d); e[random.randrange(4, 400)] = random.randrange(256); (T/'z').write_bytes(e)
        r = write(T/'z', T/'zz', 'a', 'b', 'c'); seen[r[:7]] = seen.get(r[:7], 0) + 1
        if r == 'ok': check((T/'zz').read_bytes()[-20000:] == bytes(e)[-20000:], 'damaged ' + n)
print(len(made), 'files changed twice;', seen, '; failures:', bad); sys.exit(bad > 0)
