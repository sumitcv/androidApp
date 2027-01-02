"""Prints what the tests found, shortly."""
import glob, html, re
for name in glob.glob('App/build/test-results/testDebugUnitTest/*.xml'):
    text = open(name, encoding='utf-8').read()
    print(re.search(r'<testsuite [^>]*', text).group(0)[:150])
    for test, message in re.findall(r'<testcase name="([^"]+)"[^>]*>\s*<failure message="([^"]*)"', text):
        print('==', test); print(html.unescape(message)[:2600])
