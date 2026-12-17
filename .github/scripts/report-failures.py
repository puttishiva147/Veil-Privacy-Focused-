"""Turn Gradle and JUnit failures into GitHub annotations."""
import glob, pathlib, re, sys, xml.etree.ElementTree as ET

lines = []
for report in glob.glob("app/build/**/TEST-*.xml", recursive=True):
    for case in ET.parse(report).getroot().iter("testcase"):
        for problem in list(case.findall("failure")) + list(case.findall("error")):
            detail = (problem.get("message") or problem.text or "").strip().splitlines()[:4]
            lines.append(f"{case.get('classname')}.{case.get('name')}: " + " | ".join(detail))
for log in sys.argv[1:]:
    path = pathlib.Path(log)
    if path.exists():
        text = path.read_text(errors="replace")
        lines += re.findall(r"^(?:e: .*|.*error: .*|\* What went wrong:\n.*\n?.*)", text, re.M)
if lines:
    body = "\n".join(lines[:30])[:3500]
    print("::error title=Build failures::" + body.replace("%", "%25").replace("\n", "%0A"))
