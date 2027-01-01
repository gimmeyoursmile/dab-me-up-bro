"""Compile against an installed PrismLauncher 26.3 profile. Python 3.10+, JDK 25."""
import os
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
server.append(match(libs,'com/google/guava/guava/*/*.jar'))
client = [match(libs, p) for p in ('com/mojang/minecraft/26.3/*-client.jar',
          'net/fabricmc/fabric-loader/*/*.jar', 'net/fabricmc/sponge-mixin/*/*.jar',
          'io/netty/netty-buffer/*/*.jar', 'io/netty/netty-common/*/*.jar',
          'com/mojang/brigadier/*/*.jar', 'com/mojang/datafixerupper/*/*.jar',
          'org/joml/joml/*/*.jar', 'it/unimi/dsi/fastutil/*/*.jar')]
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
    for side, cp in [('paper', server), ('fabric', client)]:
        out = root/side
        compile_to(out, [*Path('common').rglob('*.java'), *Path(side).rglob('*.java')], cp)
        jar = dist/f'VoicePings-{side}-26.3-{release}.jar'
        run([jdk/'jar', '--create', '--file', jar, '-C', out, '.', '-C', Path(side)/'resources', '.'], check=True)
        print(jar, flush=True)
    tests = root/'tests'
    compile_to(tests, Path('tests').rglob('*.java'), [root/'paper'])
    run([jdk/'java', '-ea', '-cp', os.pathsep.join(map(str, [root/'paper', tests])), 'dev.voicepings.Checks'], check=True)

bundle = dist/f'VoicePings-26.3-{release}.zip'
with ZipFile(bundle,'w',ZIP_DEFLATED) as archive:
    for side in ('paper','fabric'):
        jar = dist/f'VoicePings-{side}-26.3-{release}.jar'
        archive.write(jar,jar.name)
    for directory in ('paper','fabric','common','tests','smoke'):
        for file in sorted(Path(directory).rglob('*')):
            if file.is_file() and file.suffix in ('.py','.java','.json','.yml'):
                archive.write(file)
    for file in ('README.md','build.py','.gitignore'):
        archive.write(file)
print(bundle)
