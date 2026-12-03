from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
F28 = ROOT / "f28"

programs = {
    "01_calcul": "5 6 42 3.5 7 2.5",
    "02_vars": "5 3 15 10 30 30",
    "03_max": "<function> 7 10",
    "04_sign": "<function> -1 0 1",
    "05_factorial": "<function> 120 3628800",
    "06_loops": "<function> 128 1024 0 null 5",
    "07_lists": "(10 20 30)\n10\n(20 30)\n(5 10 20 30)\n(plus 2 3)\n5",
    "08_types": "true false true true true true true",
    "09_logic": "true true false true false true <function> true false",
    "10_closures": "81 <function> 42 <function> <function> 15",
    "11_calculator": "<function> 660.0",
}

cases = [
    ("(setq x 7) (plus 0 x) (plus x 0)", "7\n7\n7"),
    ("(setq x -0.0) (plus +00 x) (plus x -00)", "-0.0\n0.0\n0.0"),
    ("(setq x 1) (plus (minus 2 2) (setq x (plus x 1))) x", "1\n2\n2"),
    ("(setq x 9223372036854775807) (plus (plus 0 x) 0)", "9223372036854775807\n9223372036854775807"),
    ("(setq plus minus) (plus 0 3)", "<function>\n-3"),
    ("(func f (x) (plus x 0)) (f 3.5)", "<function>\n3.5"),
    ("(setq x 3) (isreal (plus 0.0 x))", "3\ntrue"),
    ("(setq 𐐀7 9) 𐐀7", "9\n9"),
    ("(cond true (return 7) 0) (plus true 1)", "7"),
    ("(prog () (plus (return 8) (plus true 1)))", "8"),
    ("(setq x (return 4)) (plus 1)", "4"),
    ("(cond (return 3) (plus 1) 2) (plus 1)", "3"),
    ("(cond (equal 1 2) (return 1) (return 2)) (plus 1)", "2"),
    ("(while true (prog () (break) (plus 1))) 3", "null\n3"),
    ("(while (break) (plus 1)) 4", "null\n4"),
    ("(while true (return 5)) (plus 1)", "5"),
    ("(plus 2 (times 3 4))", "14"),
    ("(cond true 7 (plus true 2))", "7"),
    ("(cond false (plus 1) 2)", "2"),
    ("(cond (less 1 2) 7 (plus 1))", "7"),
    ("(cond false 1)", "null"),
    ("(setq n 0) (cond true (setq n 1) (setq n 2)) n", "0\n1\n1"),
    ("(setq n 0) (cond false (setq n 1) (setq n 2)) n", "0\n2\n2"),
    ("(setq n 0) (cond false (setq n 1)) n", "0\nnull\n0"),
    ("(setq n 2) (plus n 4)", "2\n6"),
    ("(prog (plus) (setq plus not) (plus true)) (plus 1 2)", "false\n3"),
    ("(func f (plus) (plus true)) (f not)", "<function>\nfalse"),
    ("(func f () (plus true)) (setq plus not) (f)", "<function>\n<function>\nfalse"),
    ("(func f () (plus 1 2)) (setq plus times) (f)", "<function>\n<function>\n2"),
    ("(setq f (lambda (p) (cond (less p 0) plus minus))) ((f -1) 1 2) ((f 1) 1 2)",
     "<function>\n3\n-1"),
    ("(setq x 9) (prog () (setq x null) x) x", "9\nnull\n9"),
    ("(setq x 1) (plus (setq x 3) x)", "1\n6"),
    ("(setq n 0) (and false (equal (setq n 1) 1)) n", "0\nfalse\n1"),
    ("(func f (a b) b) (f (setq f not) 2) (f false)", "<function>\n2\ntrue"),
    ("(setq x 0) (while (less x 2) (setq x (plus x 1))) x", "0\nnull\n2"),
    ("(func stop () (break)) (while true (stop)) 8", "<function>\nnull\n8"),
    ("(func f () (plus (prog () (return 3) 99) 4)) (f)", "<function>\n7"),
    ("(return 7) (plus true 2)", "7"),
    ("1 (break) (plus 1)", "1"),
    ("'(plus true 2) (quote (plus 1)) ''x", "(plus true 2)\n(plus 1)\n(quote x)"),
    ("(eval (cons 'plus '(2 3))) (eval 'x) (eval ())", "5\nx\n()"),
    ("(eval (cons (lambda (x) (plus x 1)) '(2)))", "3"),
    ("(setq e eval) (e '(setq plus minus)) (plus 5 2)", "<function>\n<function>\n3"),
    ("(setq quote minus) ((cond true quote plus) 6 2)", "<function>\n4"),
    ("(less 9007199254740992 9007199254740993) (less false true)", "true\ntrue"),
    ("(divide 4 2) (divide 2 4) (divide 4.0 2)", "2\n0.5\n2.0"),
    ("(equal -0.0 0.0) (isnull ()) (islist null)", "true\nfalse\nfalse"),
]

errors = [
    ("(prog (x) (plus 0 x))", "Expected a number at 1:19"),
    ("(plus (cond false 1 true) 0)", "Expected a number at 1:7"),
    ("(plus 0 missing)", "Unknown name missing at 1:9"),
    ("unknown", "Unknown name unknown at 1:1"),
    ("(prog () (setq f plus)\n(f 1))", "f expects 2 arguments, got 1 at 2:1"),
    ("(prog () (setq x true)\n(plus x 2))", "Expected a number at 2:7"),
    ("(1 2)", "Not a function at 1:2"),
    ("(divide 4 0)", "Division by zero at 1:1"),
    ("(plus 9223372036854775807 1)", "Integer overflow at 1:1"),
    ("(divide -9223372036854775808 -1)", "Integer overflow at 1:1"),
    ("(plus 9223372036854775808 1)", "Number out of range at 1:7"),
    ("(head '())", "head of empty list at 1:7"),
    ("(lambda (x x) x)", "Duplicate name x at 1:12"),
    ("(plus (cond false 0 true) 1)", "Expected a number at 1:7"),
    ("(cond (less 2 1) 7 (plus 1))", "plus expects 2 arguments, got 1 at 1:20"),
]

with tempfile.TemporaryDirectory() as temp:
    temp = Path(temp)
    source = temp / "test.f"
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(temp),
                    *map(str, F28.glob("*.java")), str(ROOT / "tests/OriginalTree.java")], check=True)

    def run(*args):
        result = subprocess.run(args, cwd=temp, capture_output=True, encoding="utf-8", timeout=30)
        return result.returncode, result.stdout, result.stderr

    def java(*args):
        return run("java", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                   "-cp", str(temp), *map(str, args))

    def compare(path, wanted):
        raw = java("OriginalTree", path)
        optimized = java("Interpreter", "run", path)
        assert raw == optimized == wanted, (path.read_text(encoding="utf-8"), raw, optimized, wanted)

    assert {p.stem for p in (F28 / "programs").glob("*.f")} == programs.keys()
    for name, values in programs.items():
        output = values if "\n" in values else "\n".join(values.split())
        compare(F28 / "programs" / (name + ".f"), (0, output + "\n", ""))
    for code, output in cases:
        source.write_text(code, encoding="utf-8")
        assert java("Interpreter", "check", source) == (0, "OK\n", ""), code
        compare(source, (0, output + "\n", ""))
    for code, message in errors:
        source.write_text(code, encoding="utf-8")
        compare(source, (1, "", "F error: " + message + "\n"))

    source.write_text("42\n(divide 1 0)", encoding="utf-8")
    compare(source, (1, "42\n", "F error: Division by zero at 2:1\n"))
    source.write_text("(func f () (f)) (f)", encoding="utf-8")
    assert java("Interpreter", "run", source) == (
        1, "<function>\n", "F error: nesting or recursion exceeds the Java stack limit\n")

    for name, message in [
        ("arity", "plus expects 2 arguments, got 1 at 1:1"),
        ("type", "plus expects a number at 1:7"),
    ]:
        path = F28 / "errors" / ("analyzer_" + name + ".f")
        raw_message = message if name == "arity" else "Expected a number at 1:7"
        assert java("OriginalTree", path) == (1, "", "F error: " + raw_message + "\n")
        for mode in ("check", "opt", "run"):
            assert java("Interpreter", mode, path) == (1, "", "F error: " + message + "\n")
    source.write_text("42\n(plus 1)\n(plus true 2)", encoding="utf-8")
    assert java("Interpreter", "run", source) == (1, "",
        "F error: plus expects 2 arguments, got 1 at 2:1\nF error: plus expects a number at 3:7\n")

    for code, tree in [
        ("(plus (minus 3 3) x)", "CheckedNumber @1:1\n    Atom x @1:19"),
        ("(plus x -00)", "CheckedNumber @1:1\n    Atom x @1:7"),
        ("(plus 0 4)", "Integer 4 @1:1"),
        ("(plus 2 (times 3 4))", "Integer 14 @1:1"),
        ("(cond true 8 3)", "Integer 8 @1:12"),
        ("(cond false 1 2)", "Integer 2 @1:15"),
        ("(cond false 1)", "Null @1:1"),
    ]:
        source.write_text(code, encoding="utf-8")
        assert java("Interpreter", "opt", source) == (0, "Program\n  " + tree + "\n", ""), code
    for code in ["'(plus 2 3)", "(quote (cond false 1 2))", "(divide 1 0)",
                 "'(plus 0 x)", "(setq plus minus) (plus 0 x)", "(plus x 0.0)",
                 "(plus 9223372036854775807 1)", "(setq plus minus) (plus 2 3)"]:
        source.write_text(code, encoding="utf-8")
        assert java("Interpreter", "opt", source) == java("Parser", source), code


print(f"PASS: {len(programs)} programs, {len(cases)} execution cases, {len(errors)} runtime errors")
print("PASS: analyzer and optimizer")
