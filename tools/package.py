"""Build a portable local demo archive from an already built application."""
import json
import re
from pathlib import Path
from xml.etree import ElementTree
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parents[1]
version = ElementTree.parse(root / 'backend/pom.xml').findtext('{http://maven.apache.org/POM/4.0.0}version')
if not version or version != json.loads((root / 'frontend/package.json').read_text(encoding='utf-8'))['version']:
    raise ValueError('Frontend and backend versions must match')
database = 'xianghe_v05'
instructions = (root / 'docs/一期实施/部署说明.md').read_bytes()
guide = instructions.decode('utf-8-sig')
title = guide.lstrip().partition('\n')[0]
if not re.search(rf'(?<![\d.]){re.escape(version)}(?![\d.])', title):
    raise ValueError(f'The deployment guide title must identify version {version}')
if not re.search(rf"""\bDB_NAME\s*=\s*['"]?{re.escape(database)}\b""", guide):
    raise ValueError(f'The deployment guide must show DB_NAME={database}')
jar = root / f'backend/target/xianghe-{version}.jar'
with ZipFile(jar) as built:
    if f'Implementation-Version: {version}'.encode() not in built.read('META-INF/MANIFEST.MF').splitlines():
        raise ValueError('The packaged JAR version does not match the project version')
    static = 'BOOT-INF/classes/static/'
    dist = root / 'frontend/dist'
    assets = {str(p.relative_to(dist).as_posix()):p for p in dist.rglob('*') if p.is_file()}
    staged = {key[len(static):] for key in built.namelist() if key.startswith(static) and not key.endswith('/')}
    if staged != set(assets) or 'index.html' not in staged:
        raise ValueError('Run mvn clean package after rebuilding frontend')
    for name, path in assets.items():
        if built.read(static + name) != path.read_bytes():
            raise ValueError(f'Frontend asset differs from the JAR: {name}')
    if 'BOOT-INF/classes/schema.sql' not in built.namelist():
        raise ValueError('Missing schema.sql in the JAR')
    if any('.local' in f or f.endswith(('.pass','users.properties','.cnf')) for f in built.namelist()):
        raise ValueError('Local files or credentials detected in the JAR')
out = root / f'release/xianghe-{version}.zip'
out.parent.mkdir(exist_ok=True)
with ZipFile(out,'w',ZIP_DEFLATED) as packed:
    packed.write(jar,'xianghe.jar')
    for name in ['start.cmd','start.command','tools/CreateDemo.java','tools/Start.java']:
        packed.write(root/name,name)
    packed.writestr('README.md', instructions)
with ZipFile(out) as check:
    damaged = check.testzip()
    if damaged is not None:
        raise ValueError(f'Damaged entry in the release ZIP: {damaged}')
    print('OK',out,check.namelist())
