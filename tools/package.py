"""Build a portable local demo archive from an already built application."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parents[1]
jar = root / 'backend/target/xianghe-0.4.0.jar'
with ZipFile(jar) as built:
    static = 'BOOT-INF/classes/static/'
    dist = root / 'frontend/dist'
    assets = {str(p.relative_to(dist).as_posix()):p for p in dist.rglob('*') if p.is_file()}
    staged = {key[len(static):] for key in built.namelist() if key.startswith(static) and not key.endswith('/')}
    assert staged == set(assets) and 'index.html' in staged, 'Run mvn clean package after rebuilding frontend'
    for name, path in assets.items():
        assert built.read(static + name) == path.read_bytes(), name
    assert 'BOOT-INF/classes/schema.sql' in built.namelist()
    assert not any('.local' in f or f.endswith(('.pass','users.properties','.cnf')) for f in built.namelist())
out = root / 'release/xianghe-0.4.0.zip'
out.parent.mkdir(exist_ok=True)
with ZipFile(out,'w',ZIP_DEFLATED) as packed:
    packed.write(jar,'xianghe.jar')
    for name in ['start.cmd','start.command','tools/CreateDemo.java','tools/Start.java']:
        packed.write(root/name,name)
    packed.write(root/'docs/一期实施/部署说明.md','README.md')
with ZipFile(out) as check:
    assert check.testzip() is None
    print('OK',out,check.namelist())
