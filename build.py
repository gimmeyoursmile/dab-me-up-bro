"""Compile against an installed PrismLauncher 26.3 profile. Python 3.10+, JDK 25."""
import hashlib, os, sys
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory
from urllib.request import urlopen
from zipfile import ZipFile, is_zipfile, ZIP_DEFLATED
import json

os.chdir(Path(__file__).resolve().parent)
prism = Path(os.getenv('PRISM', Path.home()/'.local/share/PrismLauncher'))
mods = Path(os.getenv('MODS', prism/'instances/SLand/minecraft/mods'))
jdk = Path(os.getenv('JAVA_HOME', prism/'java/java-runtime-epsilon'))/'bin'
key = Path(os.getenv('DABMEUPBRO_SIGNING_KEY', Path.home()/'.config/dabmeupbro/release.pk8')).expanduser().resolve()
public = Path('release.pub')
if sys.argv[1:] == ['--init-signing']:
    if key.is_relative_to(Path.cwd()):
        raise ValueError('Generate the signing key outside the repository')
    run([jdk/'java', 'tools/SignRelease.java', 'init', key, public], check=True)
    print(f'Public key: {public}; keep a private backup of {key}')
    sys.exit()
if sys.argv[1:] not in ([], ['--release']):
    raise SystemExit('usage: python3 build.py [--init-signing | --release]')
if not public.is_file():
    raise SystemExit('Missing trust anchor: release.pub')
if not key.is_file() and ('--release' in sys.argv or 'DABMEUPBRO_SIGNING_KEY' in os.environ):
    raise SystemExit('Release signing key not found: '+str(key))
dist = Path('dist')
dist.mkdir(exist_ok=True)
release = json.loads(Path('fabric/resources/fabric.mod.json').read_text(encoding='utf-8'))['version']
if f'version: {release}' not in Path('paper/resources/plugin.yml').read_text(encoding='utf-8').splitlines():
    raise ValueError('Paper and Fabric versions differ')
deps = Path('.deps')
deps.mkdir(exist_ok=True)

def dependency(name, url):
    path = deps/(name+'.jar')
    if not is_zipfile(path):
        with urlopen(url, timeout=60) as response:
            path.write_bytes(response.read())
        if not is_zipfile(path):
            raise RuntimeError('Expected jar: '+url)
    return path

def match(root, pattern):
    files = list(root.glob(pattern))
    if not files:
        raise FileNotFoundError(f'{root}/{pattern}')
    return max(files, key=lambda path: path.stat().st_mtime)

def compile_to(dest, sources, cp):
    run([jdk/'javac', '-encoding', 'UTF-8', '-proc:none', '--release', '25', '-classpath',
         os.pathsep.join(map(str, cp)), '-d', dest, *sources], check=True)

paper_repo = 'https://repo.papermc.io/repository/maven-public/'
version = '26.3.build.278-stable'
server = [dependency('annotations', 'https://repo.maven.apache.org/maven2/org/jetbrains/annotations/26.0.2/annotations-26.0.2.jar'),
          dependency('paper', paper_repo+f'io/papermc/paper/paper-api/{version}/paper-api-{version}.jar'),
          dependency('voice', 'https://maven.maxhenkel.de/repository/public/de/maxhenkel/voicechat/voicechat-api/2.6.27/voicechat-api-2.6.27.jar'),
          dependency('bungee', paper_repo+'net/md-5/bungeecord-chat/1.21-R0.2-deprecated+build.21/bungeecord-chat-1.21-R0.2-deprecated+build.21.jar')]
for a in ('adventure-api','adventure-key'):
    server.append(dependency(a, f'https://repo.maven.apache.org/maven2/net/kyori/{a}/5.2.0/{a}-5.2.0.jar'))

libs = prism/'libraries'
gson = match(libs,'com/google/code/gson/gson/*/*.jar')
server.append(gson)
server.append(match(libs,'com/google/guava/guava/*/*.jar'))
client = [match(libs, p) for p in ('com/mojang/minecraft/26.3/*-client.jar',
          'net/fabricmc/fabric-loader/*/*.jar', 'net/fabricmc/sponge-mixin/*/*.jar',
          'io/netty/netty-buffer/*/*.jar', 'io/netty/netty-common/*/*.jar',
          'com/mojang/brigadier/*/*.jar', 'com/mojang/datafixerupper/*/*.jar',
          'org/joml/joml/*/*.jar', 'it/unimi/dsi/fastutil/*/*.jar')]
client.append(gson)
mini = match(mods, 'xaerominimap-fabric-26.3-*.jar')
client.extend([mini, match(mods, 'xaeroworldmap-fabric-26.3-*.jar')])
with TemporaryDirectory() as tmp:
    root = Path(tmp)
    for jar in [mini, match(mods, 'fabric-api-*+26.3.jar')]:
        with ZipFile(jar) as archive:
            for name in archive.namelist():
                if name.endswith('.jar') and Path(name).name.startswith(('xaerolib-', 'fabric-api-base-', 'fabric-lifecycle-events-', 'fabric-networking-api-', 'fabric-rendering-v1-', 'fabric-key-mapping-api-')):
                    nested = root/Path(name).name
                    nested.write_bytes(archive.read(name))
                    client.append(nested)
    fabric = dist/f'DabMeUpBro-fabric-26.3-{release}.jar'
    paper = dist/f'DabMeUpBro-paper-26.3-{release}.jar'
    manifest = None

    def add_client(archive):
        if manifest:
            archive.writestr('client.update', manifest)
        archive.write(fabric, fabric.name)

    for side, cp in [('fabric', client), ('paper', server)]:
        out = root/side
        compile_to(out, [*Path('common').rglob('*.java'), *Path(side).rglob('*.java')], cp)
        package = out/'dev/dabmeupbro'
        (package/'release.pub').write_bytes(public.read_bytes())
        if side=='paper' and manifest:
            with ZipFile(package/'client.zip','w') as archive:
                add_client(archive)
        jar = fabric if side=='fabric' else paper
        run([jdk/'jar', '--create', '--file', jar, '-C', out, '.', '-C', Path(side)/'resources', '.'], check=True)
        print(jar, flush=True)
        if side=='fabric':
            if key.is_file():
                data=jar.read_bytes()
                header=f'{jar.name}\n{len(data)}\n{hashlib.sha256(data).hexdigest()}\n'.encode('ascii')
                signature=run([jdk/'java','tools/SignRelease.java','sign',key,public],input=header,capture_output=True)
                if signature.returncode:
                    raise SystemExit(signature.stderr.decode(errors='replace'))
                manifest=header+signature.stdout
                print('Signed Fabric client update (Ed25519)', flush=True)
            else:
                print('Local build: no signing key, client redistribution disabled', flush=True)
    tests = root/'tests'
    test_cp = [root/'paper',root/'fabric',gson]
    compile_to(tests, Path('tests').rglob('*.java'), test_cp)
    java = [jdk/'java', '-ea', '-cp', os.pathsep.join(map(str, [*test_cp,tests]))]
    run([*java,'dev.dabmeupbro.Checks'], check=True)
    run([*java,'dev.dabmeupbro.UpdateChecks',*([fabric] if manifest else [])], check=True)

bundle = dist/f'DabMeUpBro-26.3-{release}.zip'
with ZipFile(bundle,'w',ZIP_DEFLATED) as archive:
    add_client(archive)
    archive.write(paper,paper.name)
    for directory in ('paper','fabric','common','tests','smoke','tools'):
        for file in sorted(Path(directory).rglob('*')):
            if file.is_file() and file.suffix in ('.py','.java','.json','.yml'):
                archive.write(file)
    for file in ('README.md','build.py','.gitignore','release.pub'):
        archive.write(file)
print(bundle)
