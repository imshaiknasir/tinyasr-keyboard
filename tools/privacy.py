"""Source invariants only. Inspect the merged APK separately before device tests."""
from pathlib import Path
import xml.etree.ElementTree as ET
if not __debug__: raise SystemExit('Use Python without -O for privacy checks')
app = Path(__file__).resolve().parents[1] / 'hex/android/app'
main = app / 'src/main'
root = ET.parse(main / 'AndroidManifest.xml')
name = '{http://schemas.android.com/apk/res/android}name'
node = '{http://schemas.android.com/tools}node'
perms = {e.get(name) for e in root.findall('uses-permission') if e.get(node) != 'remove'}
assert perms == {'android.permission.' + p for p in ('RECORD_AUDIO','VIBRATE','MODIFY_AUDIO_SETTINGS','INTERNET','REQUEST_INSTALL_PACKAGES')}
components = list(root.find('application'))
assert {c.get(name) for c in components} == {'.LocalSetup', '.keyboard.HexKeyboard', '.HexRecognitionService',
    '.updates.UpdateActivity', 'androidx.core.content.FileProvider'}
for c in components:
    if c.get(name) in ('.updates.UpdateActivity', 'androidx.core.content.FileProvider'):
        assert c.get(name.replace('}name','}exported')) == 'false'
assert root.find('application').get(name.replace('}name','}usesCleartextTraffic')) == 'false'
paths = ET.parse(main / 'res/xml/update_paths.xml').getroot()
assert len(paths) == 1 and paths[0].tag == 'cache-path' and paths[0].get('path') == 'updates/'
assert next(c for c in components if c.get(name) == '.HexRecognitionService').get(name.replace('}name','}enabled')) == 'false'
assert root.find('application/service').get(name.replace('}name','}permission')) == 'android.permission.BIND_INPUT_METHOD'
assert root.find('application').get(name.replace('}name','}allowBackup')) == 'false'
gradle = (app / 'build.gradle.kts').read_text()
cmake = (main / 'cpp/CMakeLists.txt').read_text()
for token in ('https://','openConnection(', 'FetchContent_Declare', 'ExternalProject_Add', 'hexFeedbackKey'):
    assert token not in gradle + cmake, token
pkg = main / 'java/ly/anoma/hex'
updater = pkg / 'updates/GitHubUpdates.kt'
assert [p for p in pkg.rglob('*.kt') if '.openConnection(' in p.read_text()] == [updater]
for forbidden in ('InputConnection', 'ClipboardManager', 'EditorInfo', 'AudioRecord', 'android.util.Log'):
    assert forbidden not in updater.read_text()
ime = (pkg / 'keyboard/HexKeyboard.kt').read_text()
for token in ('setPrimaryClip(', 'PersonalDictionary.add(', 'MainActivity::class'):
    assert token not in ime
speech = (pkg / 'speech/LocalSpeech.kt').read_text().split('internal class LocalSpeech')[1].split('/**')[0]
assert 'TinyAsr.decode(' in speech and 'SpeechModel.' not in speech
print('Source privacy and routing checks passed')
