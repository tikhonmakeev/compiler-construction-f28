import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

class OriginalTree {
    static void snapshot(Parser.Node node, StringBuilder out) {
        out.append('[').append(node.token);
        for (var child : node.children) snapshot(child, out);
        out.append(']');
    }

    static String snapshot(List<Parser.Node> program) {
        var out = new StringBuilder();
        for (var node : program) snapshot(node, out);
        return out.toString();
    }

    public static void main(String[] args) throws Exception {
        var program = new Parser(Lexer.lex(Files.readString(Path.of(args[0])))).program();
        String before = snapshot(program);
        var analyzer = new Analyzer(program);
        if (!before.equals(snapshot(program))) throw new AssertionError("Analyzer changed the tree");
        new Optimizer(analyzer).optimize(program);
        if (!before.equals(snapshot(program))) throw new AssertionError("Optimizer changed the input");
        try {
            Interpreter.run(program);
        } catch (Lexer.LangError e) {
            System.err.println("F error: " + e.getMessage());
            System.exit(1);
        }
    }
}
