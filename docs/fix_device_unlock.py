import re, sys
p = sys.argv[1]
s = open(p).read()
pat = re.compile(r'mDeviceCredentialResultLauncher\?\.launch\((\s*ContextCompat\.getSystemService\(.*?createConfirmDeviceCredentialIntent\(\s*promptTitle,\s*promptDescription\s*\))\s*\)', re.S)
n, c = pat.subn(r'\1?.let { mDeviceCredentialResultLauncher?.launch(it) }', s)
print("replaced", c)
open(p, "w").write(n)
