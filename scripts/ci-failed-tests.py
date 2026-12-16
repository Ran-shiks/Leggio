"""Prints the failed instrumented tests (name and message) from the Gradle result files, so a CI log shows them."""
import glob
import xml.etree.ElementTree as ET

files = glob.glob('**/build/outputs/androidTest-results/**/*.xml', recursive=True)
print(f'===== FAILED SCREEN TESTS ({len(files)} result file(s)) =====')
failed = 0
for f in files:
    for case in ET.parse(f).getroot().iter('testcase'):
        for bad in list(case.findall('failure')) + list(case.findall('error')):
            failed += 1
            print('FAILED:', case.get('classname'), case.get('name'))
            print('    ' + (bad.get('message') or bad.text or '')[:700].replace('\n', '\n    '))
print(f'===== {failed} failed =====')
