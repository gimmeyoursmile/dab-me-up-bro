from pathlib import Path
import json, os, shutil, subprocess, tempfile

base = Path(__file__).resolve().parents[1]
release = json.loads((base/'fabric/resources/fabric.mod.json').read_text(encoding='utf-8'))['version']
prism = Path(os.getenv('PRISM', Path.home()/'.local/share/PrismLauncher')).resolve()
mods = Path(os.getenv('MODS', prism/'instances/SLand/minecraft/mods'))
jdk = Path(os.getenv('JAVA_HOME', prism/'java/java-runtime-epsilon')).resolve()/'bin'
with tempfile.TemporaryDirectory() as root:
    target = Path(root)/'mods'
    target.mkdir()
    for jar in [*mods.glob('xaero*.jar'), *mods.glob('fabric-api-*.jar'), *mods.glob('voicechat-fabric-*.jar'),
                base/f'dist/DabMeUpBro-fabric-26.3-{release}.jar']:
        shutil.copyfile(jar,target/jar.name)
    cp = os.pathsep.join(str(j) for j in (prism/'libraries').rglob('*.jar'))
    subprocess.run([jdk/'javac','-proc:none','-cp',cp,'-d',root,base/'smoke/Smoke.java'],cwd=root,check=True)
    result = subprocess.run([jdk/'java','-Xmx1G','-Djava.awt.headless=true','-Dfabric.noGui=true',
                             '-cp',root+os.pathsep+cp,'Smoke'],cwd=root,stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT,text=True,timeout=60)
    print(result.stdout[-3500:] if result.returncode else '\n'.join(l for l in result.stdout.splitlines() if l.startswith('OK:')))
    raise SystemExit(result.returncode)
