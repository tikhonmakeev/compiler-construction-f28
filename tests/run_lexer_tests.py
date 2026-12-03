from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
DEMO = ROOT / "f28"


def run(classes, source):
    result = subprocess.run(
        ["java", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
         "-cp", str(classes), "Lexer", str(source)],
        capture_output=True, encoding="utf-8",
    )
    return result.returncode, result.stdout, result.stderr


with tempfile.TemporaryDirectory() as temp:
    temp = Path(temp)
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(temp), str(DEMO / "Lexer.java")], check=True)

    programs = sorted((DEMO / "programs").glob("*.f"))
    for source in programs:
        status, tokens, error = run(temp, source)
        assert status == 0 and tokens.rstrip().endswith("EOF") and not error, source
    assert run(temp, DEMO / "errors" / "lexer_error.f") == (
        1, "", "F error: Unexpected character '.' at 3:12\n")

    positions = temp / "positions.f"
    positions.write_bytes("// comment\r\n(plus счёт2 -1.5)\n'x true false null truex +4".encode("utf-8"))
    result = run(temp, positions)
    assert result[0] == 0, result
    assert result[1].splitlines() == [
        "2:1 LPAREN (", "2:2 IDENTIFIER plus", "2:7 IDENTIFIER счёт2",
        "2:13 REAL -1.5", "2:17 RPAREN )", "3:1 QUOTE '",
        "3:2 IDENTIFIER x", "3:4 BOOLEAN true", "3:9 BOOLEAN false",
        "3:15 NULL null", "3:20 IDENTIFIER truex", "3:26 INTEGER +4", "3:28 EOF ",
    ], result[1]
    positions.write_bytes("𐐀x𐐁2 // конец\r𐐂".encode("utf-8"))
    assert run(temp, positions) == (0, "1:1 IDENTIFIER 𐐀x𐐁2\n2:1 IDENTIFIER 𐐂\n2:2 EOF \n", "")
    positions.write_bytes("𐐀 🐈".encode("utf-8"))
    assert run(temp, positions) == (1, "", "F error: Unexpected character '🐈' at 1:3\n")
    positions.write_text("(plus 1 @)", encoding="utf-8")
    result = run(temp, positions)
    assert result[0] == 1 and "Unexpected character '@' at 1:9" in result[2], result

print(f"PASS: lexer ({len(programs)} programs and token checks)")
