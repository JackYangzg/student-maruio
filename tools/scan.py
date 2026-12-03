"""Check staged and working copies of project files without printing secret values."""
import pathlib, re, subprocess

pattern = re.compile(rb'(?:sk-[\w-]{20,}|-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----|(?:API_KEY|ACCESS_TOKEN)[ \t]*=[ \t]*["\']?[A-Za-z0-9_/-]{12,})', re.I)
def paths(*args):
    return subprocess.check_output(['git', 'ls-files', '-z', *args]).decode().strip('\0').split('\0')
for name in set(paths('--cached', '--others', '--exclude-standard')):
    if not name:
        continue
    path = pathlib.Path(name)
    staged = subprocess.run(['git', 'show', ':' + name], capture_output=True)
    for data in [staged.stdout, path.read_bytes() if path.is_file() else b'']:
        if pattern.search(data):
            raise SystemExit('Possible secret in ' + name)
