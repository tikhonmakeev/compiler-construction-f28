class Builtins {
    static int arity(String name) {
        return switch (name) {
            case "head", "tail", "isint", "isreal", "isbool", "isnull", "isatom",
                 "islist", "not", "eval" -> 1;
            case "plus", "minus", "times", "divide", "equal", "nonequal", "less",
                 "lesseq", "greater", "greatereq", "cons", "and", "or", "xor" -> 2;
            default -> -1;
        };
    }

    static boolean arithmetic(String name) {
        return switch (name) {
            case "plus", "minus", "times", "divide" -> true;
            default -> false;
        };
    }

    static Number literal(Parser.Node node) {
        try {
            if (node.token.kind() == Lexer.Kind.INTEGER) return Long.parseLong(node.token.text());
            double value = Double.parseDouble(node.token.text());
            if (Double.isFinite(value)) return value;
        } catch (NumberFormatException e) {
            throw node.error("Number out of range");
        }
        throw node.error("Number out of range");
    }

    static Number number(Object value, Parser.Node at) {
        if (value instanceof Number n) return n;
        throw at.error("Expected a number");
    }

    static boolean bool(Object value, Parser.Node at) {
        if (value instanceof Boolean b) return b;
        throw at.error("Expected a boolean");
    }

    static Number calculate(String name, Number a, Number b, Parser.Node at) {
        if (name.equals("divide") && b.doubleValue() == 0) throw at.error("Division by zero");
        if (a instanceof Long x && b instanceof Long y) {
            try {
                switch (name) {
                    case "plus": return Math.addExact(x, y);
                    case "minus": return Math.subtractExact(x, y);
                    case "times": return Math.multiplyExact(x, y);
                    case "divide": if (x % y == 0) return Math.divideExact(x, y);
                }
            } catch (ArithmeticException e) {
                throw at.error("Integer overflow");
            }
        }
        double x = a.doubleValue();
        double y = b.doubleValue();
        double result = switch (name) {
            case "plus" -> x + y;
            case "minus" -> x - y;
            case "times" -> x * y;
            case "divide" -> x / y;
            default -> throw new IllegalArgumentException(name);
        };
        if (!Double.isFinite(result)) throw at.error("Real overflow");
        return result;
    }

    static boolean compare(String name, Object a, Object b, Parser.Node at) {
        int order;
        if (a instanceof Long x && b instanceof Long y) order = Long.compare(x, y);
        else if (a instanceof Number x && b instanceof Number y) {
            double left = x.doubleValue();
            double right = y.doubleValue();
            order = left == right ? 0 : Double.compare(left, right);
        } else if (a instanceof Boolean x && b instanceof Boolean y) order = Boolean.compare(x, y);
        else throw at.error("Expected two numbers or two booleans");

        return switch (name) {
            case "equal" -> order == 0;
            case "nonequal" -> order != 0;
            case "less" -> order < 0;
            case "lesseq" -> order <= 0;
            case "greater" -> order > 0;
            case "greatereq" -> order >= 0;
            default -> throw new IllegalArgumentException(name);
        };
    }
}
