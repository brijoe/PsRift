"""Repository-only release hygiene and local documentation link checks."""
from pathlib import Path
import re
import subprocess
import sys

root = Path(__file__).resolve().parents[1]
paths = [root / p for p in subprocess.check_output(['git', 'ls-files', '-z'], cwd=root).decode().split('\0') if p]
errors = []
for path in paths:
    relative = path.relative_to(root)
    if relative.parts[0] == 'vendor':
        continue
    if any(p in relative.parts for p in ('node_modules', '.gradle', '.kotlin', 'build', '__pycache__')):
        errors.append(f'Build/cache tracked: {relative}')
    if path.suffix in ('.jks', '.keystore', '.apk', '.aab'):
        errors.append(f'Private key or binary artifact tracked: {relative}')
    if path.is_file() and path.suffix in ('.java', '.kt', '.py', '.json', '.md', '.yml', '.yaml', '.gradle'):
        text = path.read_text(encoding='utf-8')
        if re.search(r'192\.168\.31\.(?:38|108)\b', text):
            errors.append(f'Private device address in tracked file: {relative}')
        if ('-----BEGIN ' + 'PRIVATE KEY-----') in text or re.search(r'gh[pousr]_[A-Za-z0-9]{30,}', text):
            errors.append(f'Potential secret material: {relative}')
    if path.suffix == '.md' and path.is_file():
        text = path.read_text(encoding='utf-8')
        for dest in re.findall(r'\]\(([^\n)]+)\)', text):
            dest = dest.strip().strip('<>').split('#',1)[0]
            if not dest or '://' in dest or dest.startswith(('mailto:', '/')):
                continue
            if not (path.parent / dest).exists():
                errors.append(f'Broken local link: {relative} -> {dest}')
if errors:
    print('\n'.join(errors)); sys.exit(1)
print(f'PASS: release hygiene and relative Markdown links checked for {len(paths)} tracked paths.')
