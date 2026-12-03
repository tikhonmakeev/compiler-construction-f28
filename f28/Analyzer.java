import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

class Analyzer {
    // A known return or break stops this path.
    enum Exit { NONE, RETURN, BREAK }
    static final String ANY_NAME = "*"; // eval can bind any name in this scope
    final Set<Parser.Node> calls = new HashSet<>();
    final List<String> errors = new ArrayList<>();
    final Set<Parser.Node> conditions = new HashSet<>();
    final Set<String> unstable = new HashSet<>();
    boolean usesEval;

    Analyzer(List<Parser.Node> program) {
        for (var node : program) findBindings(node);
        scanSequence(program, new HashSet<>(), true);
    }

    Exit scanSequence(List<Parser.Node> nodes, Set<String> shadowed, boolean diagnose) {
        for (var node : nodes) {
            Exit exit = scan(node, shadowed, diagnose);
            if (exit != Exit.NONE) return exit;
        }
        return Exit.NONE;
    }

    void findBindings(Parser.Node node) {
        if (node.token.kind() == Lexer.Kind.QUOTE || node.head().equals("quote")) return;
        if (node.name().equals("eval")) usesEval = true;
        var items = node.children;
        String head = node.head();
        if ((head.equals("setq") || head.equals("func")) && items.size() > 1) {
            unstable.add(items.get(1).name());
        }
        int params = switch (head) {
            case "func" -> 2;
            case "lambda", "prog" -> 1;
            default -> -1;
        };
        if (params >= 0 && params < items.size()) {
            for (var param : items.get(params).children) unstable.add(param.name());
        }
        for (var child : items) findBindings(child);
    }

    Exit scan(Parser.Node node, Set<String> shadowed, boolean diagnose) {
        var items = node.children;
        if (node.token.kind() != Lexer.Kind.LPAREN || items.isEmpty()) return Exit.NONE;
        String name = node.head();
        switch (name) {
            case "quote" -> {}
            case "break" -> { if (items.size() == 1) return Exit.BREAK; }
            case "setq" -> {
                if (items.size() != 3) return Exit.NONE;
                Exit exit = scan(items.get(2), shadowed, diagnose);
                if (exit != Exit.NONE) return exit;
                shadowed.add(items.get(1).name());
            }
            case "func", "lambda", "prog" -> {
                int params = name.equals("func") ? 2 : 1;
                if (items.size() <= params + 1) return Exit.NONE;
                var local = new HashSet<>(shadowed);
                if (!name.equals("prog")) includeFutureBindings(local);
                if (name.equals("func")) shadowed.add(items.get(1).name());
                for (var param : items.get(params).children) local.add(param.name());
                Exit exit = scanSequence(items.subList(params + 1, items.size()), local, diagnose);
                if (name.equals("prog") && exit == Exit.BREAK) return exit;
            }
            case "cond" -> { return scanCondition(node, shadowed, diagnose); }
            case "while" -> { return scanLoop(items, shadowed, diagnose); }
            case "return" -> {
                if (items.size() == 2) {
                    Exit exit = scan(items.get(1), shadowed, diagnose);
                    return exit == Exit.BREAK ? exit : Exit.RETURN;
                }
            }
            default -> {
                boolean known = Builtins.arity(name) >= 0 && !shadowed.contains(name) && !shadowed.contains(ANY_NAME);
                Exit exit = scanSequence(items, shadowed, diagnose);
                if (exit != Exit.NONE) return exit;
                if (known) {
                    calls.add(node);
                    if (diagnose) checkCall(node);
                }
                if (name.equals("eval") || (!known && usesEval)) shadowed.add(ANY_NAME);
            }
        }
        return Exit.NONE;
    }

    Exit scanCondition(Parser.Node node, Set<String> shadowed, boolean diagnose) {
        var items = node.children;
        if (items.size() != 3 && items.size() != 4) return Exit.NONE;
        var test = items.get(1);
        Exit exit = scan(test, shadowed, diagnose);
        if (exit != Exit.NONE) return exit;
        if (test.token.kind() == Lexer.Kind.BOOLEAN) {
            conditions.add(node);
            int branch = test.token.text().equals("true") ? 2 : 3;
            if (branch < items.size()) return scan(items.get(branch), shadowed, diagnose);
        } else {
            var thenScope = new HashSet<>(shadowed);
            Exit thenExit = scan(items.get(2), thenScope, false);
            Exit elseExit = items.size() == 4 ? scan(items.get(3), shadowed, false) : Exit.NONE;
            shadowed.addAll(thenScope);
            if (thenExit == elseExit) return thenExit;
        }
        return Exit.NONE;
    }

    Exit scanLoop(List<Parser.Node> items, Set<String> shadowed, boolean diagnose) {
        if (items.size() != 3 || items.get(1).token.text().equals("false")) return Exit.NONE;
        includeFutureBindings(shadowed);
        Exit test = scan(items.get(1), shadowed, diagnose);
        if (test == Exit.RETURN) return test;
        if (test == Exit.BREAK) return Exit.NONE;
        boolean alwaysRuns = items.get(1).token.kind() == Lexer.Kind.BOOLEAN;
        Exit body = scan(items.get(2), shadowed, diagnose && alwaysRuns);
        if (alwaysRuns && body == Exit.RETURN) return body;
        return Exit.NONE;
    }

    void includeFutureBindings(Set<String> shadowed) {
        shadowed.addAll(unstable);
        if (usesEval) shadowed.add(ANY_NAME);
    }

    void checkCall(Parser.Node call) {
        int expected = Builtins.arity(call.head());
        int actual = call.children.size() - 1;
        if (expected != actual) {
            errors.add(call.arityError(expected).getMessage());
        }
        if (Builtins.arithmetic(call.head())) {
            for (int i = 1; i <= actual; i++) {
                var arg = call.children.get(i);
                if (arg.token.kind() == Lexer.Kind.BOOLEAN || arg.token.kind() == Lexer.Kind.NULL) {
                    errors.add(arg.error(call.head() + " expects a number").getMessage());
                }
            }
        }
    }
}
