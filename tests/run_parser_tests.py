"""Compile the parser and check its trees and diagnostics."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
DEMO = ROOT / "f28"

with tempfile.TemporaryDirectory() as temp:
    temp = Path(temp)
    subprocess.run([
        "javac", "-encoding", "UTF-8", "-d", str(temp),
        str(DEMO / "Lexer.java"), str(DEMO / "Parser.java"),
    ], check=True)

    def run(*args):
        return subprocess.run([
            "java", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
            "-cp", str(temp), "Parser", *map(str, args),
        ], capture_output=True, encoding="utf-8")

    source = temp / "test.f"
    trees = [
        ("(plus 1 (times 2 3))", """Program
  List @1:1
    Atom plus @1:2
    Integer 1 @1:7
    List @1:9
      Atom times @1:10
      Integer 2 @1:16
      Integer 3 @1:18
"""),
        ("'x\n'(1 ())\n''true", """Program
  Quote @1:1
    Atom x @1:2
  Quote @2:1
    List @2:2
      Integer 1 @2:3
      List @2:5
  Quote @3:1
    Quote @3:2
      Boolean true @3:3
"""),
        ("42 -3.5 +4 true false null счёт2", """Program
  Integer 42 @1:1
  Real -3.5 @1:4
  Integer +4 @1:9
  Boolean true @1:12
  Boolean false @1:17
  Null @1:23
  Atom счёт2 @1:28
"""),
        ("((lambda () 1))", """Program
  List @1:1
    List @1:2
      Atom lambda @1:3
      List @1:10
      Integer 1 @1:13
"""),
        ("// first\r\n\t(quote x) // end", """Program
  List @2:2
    Atom quote @2:3
    Atom x @2:9
"""),
    ]
    for text, wanted in trees:
        source.write_bytes(text.encode("utf-8"))
        result = run(source)
        assert result.returncode == 0 and result.stderr == "", result
        assert result.stdout == wanted, (text, result.stdout, wanted)

    errors = [
        ("", "Expected an element, found end of file at 1:1"),
        ("// comment\n", "Expected an element, found end of file at 2:1"),
        (")", "Unexpected ')' at 1:1"),
        ("(plus 1 2))", "Unexpected ')' at 1:11"),
        ("(plus 1", "Expected ')' for '(' at 1:1 at 1:8"),
        ("(x\n (y", "Expected ')' for '(' at 2:2 at 2:4"),
        ("'", "Expected an element after quote at 1:1 at 1:2"),
        ("(')", "Expected an element after quote at 1:2 at 1:3"),
        ("(plus 1 @)", "Unexpected character '@' at 1:9"),
    ]
    for text, message in errors:
        source.write_bytes(text.encode("utf-8"))
        result = run(source)
        assert result.returncode == 1, (text, result)
        assert result.stdout == "", (text, result.stdout)
        assert result.stderr.strip() == "F error: " + message, (text, result.stderr)

    for path in sorted((DEMO / "programs").glob("*.f")):
        result = run(path)
        assert result.returncode == 0 and result.stdout.startswith("Program\n"), (path, result)

    for path in sorted((DEMO / "errors").glob("*.f")):
        result = run(path)
        if path.name.startswith("analyzer_"):
            assert result.returncode == 0 and result.stdout.startswith("Program\n"), (path, result)
            continue
        assert result.returncode == 1 and result.stdout == "", (path, result)
        assert result.stderr.startswith("F error:"), (path, result)

    for text in ("unknown", "(plus 1)", "(plus true 2)", "(break)", "(return 7)",
                 "9999999999999999999999999999999999", "(4 minus times)"):
        source.write_text(text, encoding="utf-8")
        result = run(source)
        assert result.returncode == 0, (text, result)

    source.write_text("(" * 100 + "x" + ")" * 100, encoding="utf-8")
    result = run(source)
    assert result.returncode == 0 and result.stdout.count("List @") == 100, result
    assert "  " * 101 + "Atom x @1:101" in result.stdout, result.stdout
    source.write_text("(" * 50000 + "x" + ")" * 50000, encoding="utf-8")
    result = run(source)
    assert (result.returncode, result.stderr) == (1, "F error: nesting exceeds the Java stack limit\n"), result

    result = run(temp / "missing.f")
    assert result.returncode == 1 and "cannot read" in result.stderr, result
    result = run()
    assert result.returncode == 2 and "give a file" in result.stderr, result
    result = run(source, source)
    assert result.returncode == 2, result


print(f"PASS: parser ({len(trees)} trees, {len(errors)} diagnostics)")
