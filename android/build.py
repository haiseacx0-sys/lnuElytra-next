"""Build a signed APK with the official SDK tools. No Gradle or NDK required."""
from pathlib import Path
import hashlib, os, secrets, subprocess, sys, tempfile, urllib.request, zipfile

ROOT = Path(__file__).resolve().parent
OUT = ROOT / "build"
JSOUP = ("org/jsoup/jsoup/1.21.2/jsoup-1.21.2.jar",
         "f05496e255734759f0d4b5632da7b24f81313147c78c69e90ad045d096191344")
JSON = ("org/json/json/20250517/json-20250517.jar",
        "3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796")

def run(*args, **kwargs):
    subprocess.run([str(a) for a in args], check=True, cwd=ROOT, **kwargs)

def dependency(spec):
    rel, expected = spec
    path = OUT / Path(rel).name
    if not path.exists():
        with urllib.request.urlopen("https://repo.maven.apache.org/maven2/" + rel, timeout=60) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != expected:
            raise ValueError("Maven download checksum mismatch")
        path.write_bytes(data)
    if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
        raise ValueError("Dependency checksum mismatch: " + str(path))
    return path

def test():
    with tempfile.TemporaryDirectory(dir=OUT) as d:
        jars = os.pathsep.join(map(str, (dependency(JSOUP), dependency(JSON))))
        source = ROOT / "src/app/lnuelytra/campus"
        run("javac", "--release", "8", "-encoding", "UTF-8", "-d", d, "-cp", jars,
            source/"Routes.java", source/"CourseClient.java", source/"SchoolHttp.java", ROOT/"tests/FlowTest.java")
        run("java", "-ea", "-cp", d + os.pathsep + jars, "app.lnuelytra.campus.FlowTest")

def sign(signer, unsigned, apk):
    # The local release key never enters the application, source bundle or logs.
    private = Path(os.environ.get("ELYTRA_SIGNING_DIR", ROOT/".signing")).resolve()
    private.mkdir(mode=0o700, parents=True, exist_ok=True)
    store, password = private/"android.p12", private/"password"
    if not store.exists() and not password.exists():
        with password.open("x", encoding="ascii") as f:
            f.write(secrets.token_hex(32))
        password.chmod(0o600)
    env = os.environ.copy()
    env["ELYTRA_PASS"] = password.read_text(encoding="ascii").strip()
    if not store.exists():
        run("keytool", "-genkeypair", "-keystore", store, "-storetype", "PKCS12",
            "-storepass:env", "ELYTRA_PASS", "-keypass:env", "ELYTRA_PASS",
            "-alias", "elytra", "-keyalg", "RSA", "-keysize", "3072", "-validity", "10000",
            "-dname", "CN=lnuElytra Android Local Build", "-noprompt", env=env)
    run("java", "-jar", signer, "sign", "--ks", store, "--ks-key-alias", "elytra",
        "--ks-pass", "env:ELYTRA_PASS", "--v4-signing-enabled", "false", "--out", apk, unsigned, env=env)
    run("java", "-jar", signer, "verify", "--verbose", "--print-certs", apk)

def build():
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"]).resolve()
    tools = sdk/"build-tools/35.0.0"
    platform = sdk/"platforms/android-35/android.jar"
    ext = ".exe" if os.name == "nt" else ""
    aapt, align = tools/("aapt2"+ext), tools/("zipalign"+ext)
    apk = OUT/"lnuElytra-Android-1.0.0.apk"
    jsoup = dependency(JSOUP)
    with tempfile.TemporaryDirectory(dir=OUT) as temp:
        tmp = Path(temp)
        classes, android, dex = tmp/"classes", tmp/"java", tmp/"dex"
        for d in (classes, android, dex): d.mkdir()
        base = tmp/"base.apk"
        run(aapt,"compile","--dir",ROOT/"res","-o",tmp/"res.zip")
        run(aapt,"link","-I",platform,"--manifest",ROOT/"AndroidManifest.xml","--java",android,
            "-o",base,tmp/"res.zip")
        sources = sorted((ROOT/"src").rglob("*.java")) + sorted(android.rglob("*.java"))
        run("javac","-encoding","UTF-8","-source","8","-target","8","-g:none",
            "-bootclasspath",str(platform)+os.pathsep+str(tools/"core-lambda-stubs.jar"),
            "-classpath",jsoup,"-d",classes,*sources)
        program = tmp/"classes.jar"
        with zipfile.ZipFile(program, "w") as jar, zipfile.ZipFile(jsoup) as dep:
            for f in classes.rglob("*.class"): jar.write(f,f.relative_to(classes).as_posix())
            for item in dep.namelist():
                if item.startswith("org/jsoup/") and item.endswith(".class"):
                    jar.writestr(item, dep.read(item))
            license_text = dep.read("META-INF/jsoup/LICENSE")
        run("java","-cp",tools/"lib/d8.jar","com.android.tools.r8.D8","--release",
            "--min-api","26","--lib",platform,"--output",dex,program)
        with zipfile.ZipFile(base,"a") as archive:
            for f in dex.glob("*.dex"): archive.write(f,f.name,zipfile.ZIP_DEFLATED)
            archive.writestr("assets/jsoup-LICENSE.txt",license_text,zipfile.ZIP_DEFLATED)
            archive.write(ROOT.parent/"LICENSE","assets/AGPL-3.0.txt",zipfile.ZIP_DEFLATED)
        aligned = tmp/"aligned.apk"
        run(align,"-f","4",base,aligned)
        sign(tools/"lib/apksigner.jar",aligned,apk)
        run(align,"-c","4",apk)
        print(apk, apk.stat().st_size, hashlib.sha256(apk.read_bytes()).hexdigest())

if __name__ == "__main__":
    OUT.mkdir(exist_ok=True)
    if "--test" in sys.argv: test()
    else: build()
