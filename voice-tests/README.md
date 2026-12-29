# Voice protocol tests

`VoiceProtocolTest.java` checks the STUN/TURN wire codec (XOR-ADDRESS,
MESSAGE-INTEGRITY, 401 realm/nonce parsing), ICE-server JSON parsing and
endpoint selection, STUN-only fallback, PCM gain and the voice-activation
gate. It is a plain `main()` program, no test framework needed.

Compile it against a built mod jar (which contains the voice classes)
plus Gson, then run it:

```powershell
cd E:\OrphixClient
$modJar = "orphix-client-mod-1.21\build\libs\orphix-client-3.0.20+mc1.21.11.jar"
$gson = "D:\orphix-dev\gradle-home\caches\modules-2\files-2.1\com.google.code.gson\gson\2.10.1\b3add478d4382b78ea20b1671390a858002feb6c\gson-2.10.1.jar"
New-Item -ItemType Directory -Force D:\orphix-dev\tmp\voice-test-classes | Out-Null
javac -cp "$modJar;$gson" -d D:\orphix-dev\tmp\voice-test-classes voice-tests\VoiceProtocolTest.java
java -cp "D:\orphix-dev\tmp\voice-test-classes;$modJar;$gson" com.orphix.client.voice.VoiceProtocolTest
```

Worker tests: `node --test` in `cloudflare-turn-worker/`.

What these tests cannot prove: real microphone capture, two-client audio,
and Cloudflare TURN allocation with real credentials. Those need the
manual two-network test in `cloudflare-turn-worker/README.md`.
