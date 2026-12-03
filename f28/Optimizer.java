import java.util.ArrayList;
import java.util.List;

class Optimizer {
    final Analyzer analyzer;

    Optimizer(Analyzer analyzer) {
        this.analyzer = analyzer;
    }

    List<Parser.Node> optimize(List<Parser.Node> program) {
        var result = new ArrayList<Parser.Node>();
        for (var node : program) result.add(simplify(node));
        return result;
    }

    Parser.Node simplify(Parser.Node node) {
        if (node.token.kind() != Lexer.Kind.LPAREN || node.head().equals("quote")) return node;
        var items = node.children;
        if (analyzer.conditions.contains(node)) {
            int branch = items.get(1).token.text().equals("true") ? 2 : 3;
            if (branch == items.size()) return node.withToken(Lexer.Kind.NULL, "null");
            return simplify(items.get(branch));
        }
        var result = new Parser.Node(node);
        for (int i = 0; i < items.size(); i++) {
            var child = simplify(items.get(i));
            // A bare keyword in this position would turn the call into a special form.
            if (i == 0 && node.head().isEmpty() && !child.name().isEmpty()) child = items.get(i);
            result.children.add(child);
        }
        if (analyzer.calls.contains(node) && Builtins.arithmetic(node.head()) && items.size() == 3) {
            var a = result.children.get(1);
            var b = result.children.get(2);
            if (numeric(a) && numeric(b)) {
                try {
                    Number value = Builtins.calculate(node.head(), Builtins.literal(a), Builtins.literal(b), node);
                    return Interpreter.dataNode(value, node);
                } catch (Lexer.LangError e) {
                    return result;
                }
            }
            if (node.head().equals("plus")) {
                if (integerZero(a)) return withoutZero(node, b, items.get(2));
                if (integerZero(b)) return withoutZero(node, a, items.get(1));
            }
        }
        return result;
    }

    boolean numeric(Parser.Node node) {
        return node.token.kind() == Lexer.Kind.INTEGER || node.token.kind() == Lexer.Kind.REAL;
    }

    boolean integerZero(Parser.Node node) {
        return node.token.kind() == Lexer.Kind.INTEGER && node.token.text().matches("[+-]?0+");
    }

    Parser.Node withoutZero(Parser.Node call, Parser.Node operand, Parser.Node argumentSite) {
        if (operand instanceof Parser.CheckedNumber) return operand;
        return new Parser.CheckedNumber(call, operand, argumentSite);
    }
}
