from pathlib import Path
import hashlib, json, os, shutil, subprocess, sys, tempfile
from zipfile import ZipFile

base = Path(__file__).resolve().parents[1]
release = json.loads((base/'fabric/resources/fabric.mod.json').read_text(encoding='utf-8'))['version']
prism = Path(os.getenv('PRISM', Path.home()/'.local/share/PrismLauncher')).resolve()
mods = Path(os.getenv('MODS', prism/'instances/SLand/minecraft/mods'))
jdk = Path(os.getenv('JAVA_HOME', prism/'java/java-runtime-epsilon')).resolve()/'bin'
with tempfile.TemporaryDirectory() as root:
    target = Path(root)/'mods'
    target.mkdir()
    for jar in [*mods.glob('xaero*.jar'), *mods.glob('fabric-api-*.jar'), *mods.glob('voicechat-fabric-*.jar')]:
        shutil.copyfile(jar,target/jar.name)
    client = base/f'dist/DabMeUpBro-fabric-26.3-{release}.jar'
    args=[]
    if '--update' in sys.argv:
        active=target/'Local Dab Me Up Bro.jar'
        proof=Path(root)/'client.update'
        with ZipFile(base/f'dist/DabMeUpBro-26.3-{release}.zip') as z:
            proof.write_bytes(z.read('client.update'))
            assert z.read(client.name)==client.read_bytes()
        with ZipFile(client) as src, ZipFile(active,'w') as prev:
            for entry in src.infolist():
                data=src.read(entry)
                if entry.filename=='fabric.mod.json':
                    mod=json.loads(data)
                    mod['version']='0.0.1'
                    data=json.dumps(mod).encode()
                prev.writestr(entry,data)
        before=active.read_bytes()
        args=[proof,client]
    else:
        shutil.copyfile(client,target/client.name)
    cp = os.pathsep.join(str(j) for j in (prism/'libraries').rglob('*.jar'))
    subprocess.run([jdk/'javac','-proc:none','-cp',cp,'-d',root,base/'smoke/Smoke.java'],cwd=root,check=True)
    result = subprocess.run([jdk/'java','-Xmx1G','-Djava.awt.headless=true','-Dfabric.noGui=true',
                              '-cp',root+os.pathsep+cp,'Smoke',*args],cwd=root,stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT,text=True,timeout=60)
    print(result.stdout[-3500:] if result.returncode else '\n'.join(l for l in result.stdout.splitlines() if l.startswith('OK:')))
    if args and result.returncode==0:
        cache=target/'.dabmeupbro'
        backup=cache/'previous.jar.bak'
        assert backup.read_bytes()==before and active.read_bytes()==client.read_bytes()
        assert not (cache/'next.jar.pending').exists()
        print('OK: next launch gets the signed JAR, previous version backed up')
        # Exercise the Windows post-exit path on the current OS with just the old JAR as classpath.
        active.write_bytes(before)
        (cache/'next.jar.pending').write_bytes(client.read_bytes())
        subprocess.run([jdk/'java','-cp',backup,'dev.dabmeupbro.UpdateInstaller','2147483647',active.name,
                        hashlib.sha256(before).hexdigest(),hashlib.sha256(client.read_bytes()).hexdigest()],
                       cwd=target,check=True,timeout=40)
        assert active.read_bytes()==client.read_bytes()
        print('OK: standalone replacement from the previous installation')
    raise SystemExit(result.returncode)
