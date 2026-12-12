import os, re, shutil, sys

pkg_dir = 'android/app/src/main/java/com/b24/shobito'
os.makedirs(pkg_dir, exist_ok=True)
for f in ['MainActivity.java', 'OverlayService.java', 'ShobitoOverlayPlugin.java', 'BootReceiver.java']:
    shutil.copy(os.path.join('native', f), os.path.join(pkg_dir, f))

p = 'android/app/src/main/AndroidManifest.xml'
s = open(p, encoding='utf8').read()

perms = '''
    <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW"/>
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE"/>
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
    <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED"/>
'''
comps = '''
        <service android:name=".OverlayService" android:exported="false" android:foregroundServiceType="specialUse">
            <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="floating assistant overlay"/>
        </service>
        <receiver android:name=".BootReceiver" android:exported="true">
            <intent-filter><action android:name="android.intent.action.BOOT_COMPLETED"/></intent-filter>
        </receiver>
'''
if 'OverlayService' not in s:
    s = s.replace('<application', perms + '\n    <application', 1)
    s = s.replace('</application>', comps + '    </application>', 1)
    open(p, 'w', encoding='utf8').write(s)
print('native overlay patched')
