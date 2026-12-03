import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

public class Interpreter {
    record Builtin(String name) {}
    record Function(List<String> params, Parser.Node body, Env env) {}

    static class Env {
        final Map<String, Object> names = new HashMap<>();
        final Env parent;

        Env(Env parent) {
            this.parent = parent;
        }

        Object get(Parser.Node atom) {
            String name = atom.name();
            for (Env scope = this; scope != null; scope = scope.parent) {
                if (scope.names.containsKey(name)) return scope.names.get(name);
            }
            if (Builtins.arity(name) >= 0) return new Builtin(name);
            throw atom.error("Unknown name " + name);
        }
    }

    static class Return extends RuntimeException {
        final Object value;
        Return(Object value) { this.value = value; }
    }

    static class Break extends RuntimeException {}

    static class FunctionNode extends Parser.Node {
        final Object value;
        FunctionNode(Object value, Lexer.Token token) {
            super(token);
            this.value = value;
        }
    }

    static Parser.Node dataNode(Object value, Parser.Node at) {
        if (value instanceof Parser.Node node) return node;
        Lexer.Kind kind;
        if (value == null) kind = Lexer.Kind.NULL;
        else if (value instanceof Long) kind = Lexer.Kind.INTEGER;
        else if (value instanceof Double) kind = Lexer.Kind.REAL;
        else if (value instanceof Boolean) kind = Lexer.Kind.BOOLEAN;
        else return new FunctionNode(value, at.withToken(Lexer.Kind.NULL, "null").token);
        return at.withToken(kind, String.valueOf(value));
    }

    static Object quoted(Parser.Node node) {
        if (node instanceof FunctionNode f) return f.value;
        return switch (node.token.kind()) {
            case INTEGER, REAL -> Builtins.literal(node);
            case BOOLEAN -> Boolean.valueOf(node.token.text());
            case NULL -> null;
            case LPAREN, IDENTIFIER -> node;
            case QUOTE -> {
                var list = node.withToken(Lexer.Kind.LPAREN, "(");
                list.children.add(node.withToken(Lexer.Kind.IDENTIFIER, "quote"));
                list.children.add(node.children.getFirst());
                yield list;
            }
            default -> throw node.error("Invalid data");
        };
    }

    static String display(Object value) {
        if (value instanceof Parser.Node node) {
            if (!node.name().isEmpty()) return node.name();
            var words = new StringJoiner(" ", "(", ")");
            for (var child : node.children) words.add(display(quoted(child)));
            return words.toString();
        }
        if (value instanceof Function || value instanceof Builtin) return "<function>";
        return String.valueOf(value);
    }

    static String identifier(Parser.Node node) {
        if (node.name().isEmpty()) throw node.error("Expected a name");
        return node.name();
    }

    static List<String> names(Parser.Node list) {
        if (list.token.kind() != Lexer.Kind.LPAREN) throw list.error("Expected a list of names");
        List<String> names = new ArrayList<>();
        for (var node : list.children) {
            String name = identifier(node);
            if (names.contains(name)) throw node.error("Duplicate name " + name);
            names.add(name);
        }
        return names;
    }

    static void arity(Parser.Node node, int count) {
        if (node.children.size() != count + 1) {
            throw node.arityError(count);
        }
    }

    static Object eval(Parser.Node node, Env env) {
        if (node instanceof Parser.CheckedNumber checked) {
            Number value = Builtins.number(eval(node.children.getFirst(), env), checked.argumentSite);
            // Adding integer zero to real -0.0 produces +0.0.
            if (value instanceof Double && value.doubleValue() == 0.0) return 0.0;
            return value;
        }
        if (node instanceof FunctionNode f) return f.value;
        if (node.token.kind() == Lexer.Kind.IDENTIFIER) return env.get(node);
        if (node.token.kind() == Lexer.Kind.QUOTE) return quoted(node.children.getFirst());
        var items = node.children;
        if (node.token.kind() != Lexer.Kind.LPAREN || items.isEmpty()) return quoted(node);

        switch (node.head()) {
            case "quote": {
                arity(node, 1);
                return quoted(items.get(1));
            }
            case "setq": {
                arity(node, 2);
                String name = identifier(items.get(1));
                Object value = eval(items.get(2), env);
                env.names.put(name, value);
                return value;
            }
            case "lambda": {
                arity(node, 2);
                return new Function(names(items.get(1)), items.get(2), env);
            }
            case "func": {
                arity(node, 3);
                String name = identifier(items.get(1));
                var function = new Function(names(items.get(2)), items.get(3), env);
                env.names.put(name, function);
                return function;
            }
            case "prog": {
                if (items.size() < 3) throw node.error("prog expects local names and a body");
                var local = new Env(env);
                for (String name : names(items.get(1))) local.names.put(name, null);
                Object last = null;
                try {
                    for (int i = 2; i < items.size(); i++) last = eval(items.get(i), local);
                    return last;
                } catch (Return r) {
                    return r.value;
                }
            }
            case "cond": {
                if (items.size() != 3 && items.size() != 4) throw node.error("cond expects 2 or 3 arguments");
                if (Builtins.bool(eval(items.get(1), env), node.original.children.get(1))) return eval(items.get(2), env);
                return items.size() == 4 ? eval(items.get(3), env) : null;
            }
            case "while": {
                arity(node, 2);
                try {
                    while (Builtins.bool(eval(items.get(1), env), node.original.children.get(1))) eval(items.get(2), env);
                } catch (Break stop) {
                    return null;
                }
                return null;
            }
            case "return": {
                arity(node, 1);
                throw new Return(eval(items.get(1), env));
            }
            case "break": {
                arity(node, 0);
                throw new Break();
            }
            default: return call(node, env);
        }
    }

    static Object call(Parser.Node node, Env env) {
        var items = node.children;
        Object callee = eval(items.getFirst(), env);
        List<Object> args = new ArrayList<>();
        for (int i = 1; i < items.size(); i++) args.add(eval(items.get(i), env));
        if (callee instanceof Builtin b) return builtin(b.name(), args, env, node.original);
        if (!(callee instanceof Function f)) throw node.original.children.getFirst().error("Not a function");
        arity(node, f.params().size());
        var local = new Env(f.env());
        for (int i = 0; i < args.size(); i++) local.names.put(f.params().get(i), args.get(i));
        try {
            return eval(f.body(), local);
        } catch (Return r) {
            return r.value;
        }
    }

    static boolean isList(Object value) {
        return value instanceof Parser.Node n && n.token.kind() == Lexer.Kind.LPAREN;
    }

    static Parser.Node list(Object value, Parser.Node at) {
        if (isList(value)) return (Parser.Node) value;
        throw at.error("Expected a list");
    }

    static Object builtin(String name, List<Object> args, Env env, Parser.Node call) {
        arity(call, Builtins.arity(name));
        Object a = args.getFirst();
        Object b = args.size() == 2 ? args.get(1) : null;
        var first = call.children.get(1);
        if (Builtins.arithmetic(name)) {
            return Builtins.calculate(name, Builtins.number(a, first), Builtins.number(b, call.children.get(2)), call);
        }
        return switch (name) {
            case "equal", "nonequal", "less", "lesseq", "greater", "greatereq" -> Builtins.compare(name, a, b, call);
            case "isint" -> a instanceof Long;
            case "isreal" -> a instanceof Double;
            case "isbool" -> a instanceof Boolean;
            case "isnull" -> a == null;
            case "isatom" -> a instanceof Parser.Node n && !n.name().isEmpty();
            case "islist" -> isList(a);
            case "not" -> !Builtins.bool(a, first);
            case "and", "or", "xor" -> {
                boolean x = Builtins.bool(a, first);
                boolean y = Builtins.bool(b, call.children.get(2));
                yield switch (name) {
                    case "and" -> x && y;
                    case "or" -> x || y;
                    default -> x ^ y;
                };
            }
            case "eval" -> isList(a) ? eval((Parser.Node) a, env) : a;
            case "head", "tail" -> {
                var items = list(a, first).children;
                if (items.isEmpty()) throw first.error(name + " of empty list");
                if (name.equals("head")) yield quoted(items.getFirst());
                var tail = call.withToken(Lexer.Kind.LPAREN, "(");
                tail.children.addAll(items.subList(1, items.size()));
                yield tail;
            }
            case "cons" -> {
                var result = call.withToken(Lexer.Kind.LPAREN, "(");
                result.children.add(dataNode(a, first));
                result.children.addAll(list(b, call.children.get(2)).children);
                yield result;
            }
            default -> throw call.error("Unknown function " + name);
        };
    }

    static void run(List<Parser.Node> program) {
        var env = new Env(null);
        try {
            for (var node : program) System.out.println(display(eval(node, env)));
        } catch (Return r) {
            System.out.println(display(r.value));
        } catch (Break stop) {
            return;
        }
    }

    public static void main(String[] args) {
        if (args.length != 2 || !List.of("check", "opt", "run").contains(args[0])) {
            System.err.println("Usage: Interpreter <check|opt|run> <file.f>");
            System.exit(2);
        }
        try {
            var program = new Parser(Lexer.lex(Files.readString(Path.of(args[1])))).program();
            var analyzer = new Analyzer(program);
            if (!analyzer.errors.isEmpty()) {
                for (String error : analyzer.errors) System.err.println("F error: " + error);
                System.exit(1);
            }
            switch (args[0]) {
                case "check" -> System.out.println("OK");
                case "opt" -> {
                    System.out.println("Program");
                    for (var node : new Optimizer(analyzer).optimize(program)) Parser.print(node, 1);
                }
                case "run" -> run(new Optimizer(analyzer).optimize(program));
            }
        } catch (StackOverflowError e) {
            System.err.println("F error: nesting or recursion exceeds the Java stack limit");
            System.exit(1);
        } catch (IOException e) {
            System.err.println("F error: cannot read " + args[1]);
            System.exit(1);
        } catch (Lexer.LangError e) {
            System.err.println("F error: " + e.getMessage());
            System.exit(1);
        }
    }
}
