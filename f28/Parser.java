import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Parser {
    static class Node {
        final Lexer.Token token;
        final Node original;
        final List<Node> children = new ArrayList<>();

        Node(Lexer.Token token) {
            this.token = token;
            this.original = this;
        }

        Node(Node node) {
            token = node.token;
            original = node.original;
        }

        String name() {
            return token.kind() == Lexer.Kind.IDENTIFIER ? token.text() : "";
        }

        String head() {
            return children.isEmpty() ? "" : children.getFirst().name();
        }

        Node withToken(Lexer.Kind kind, String text) {
            return new Node(new Lexer.Token(kind, text, token.line(), token.column()));
        }

        Lexer.LangError error(String message) {
            return new Lexer.LangError(message + " at " + token.line() + ":" + token.column());
        }

        Lexer.LangError arityError(int count) {
            String callee = head().isEmpty() ? "Function" : head();
            String args = count == 1 ? " argument" : " arguments";
            return error(callee + " expects " + count + args + ", got " + (children.size() - 1));
        }
    }

    // After removing + 0, the operand still has to be a number.
    static class CheckedNumber extends Node {
        final Node argumentSite;

        CheckedNumber(Node call, Node operand, Node argumentSite) {
            super(call);
            children.add(operand);
            this.argumentSite = argumentSite;
        }
    }

    final List<Lexer.Token> tokens;
    int pos = 0;

    Parser(List<Lexer.Token> tokens) {
        this.tokens = tokens;
    }

    Lexer.Token current() {
        return tokens.get(pos);
    }

    Lexer.LangError error(String message) {
        Lexer.Token token = current();
        return new Lexer.LangError(message + " at " + token.line() + ":" + token.column());
    }

    List<Node> program() {
        List<Node> nodes = new ArrayList<>();
        if (current().kind() == Lexer.Kind.EOF) {
            throw error("Expected an element, found end of file");
        }
        while (current().kind() != Lexer.Kind.EOF) {
            nodes.add(element());
        }
        return nodes;
    }

    Node element() {
        Lexer.Token token = current();
        Node node = new Node(token);
        switch (token.kind()) {
            case IDENTIFIER, INTEGER, REAL, BOOLEAN, NULL -> pos++;
            case LPAREN -> {
                pos++;
                while (current().kind() != Lexer.Kind.RPAREN) {
                    if (current().kind() == Lexer.Kind.EOF) {
                        throw error("Expected ')' for '(' at " + token.line() + ":" + token.column());
                    }
                    node.children.add(element());
                }
                pos++;  // skip rparen
            }
            case QUOTE -> {
                pos++;
                if (current().kind() == Lexer.Kind.EOF || current().kind() == Lexer.Kind.RPAREN) {
                    throw error("Expected an element after quote at " + token.line() + ":" + token.column());
                }
                node.children.add(element());
            }
            case RPAREN -> throw error("Unexpected ')'");
            case EOF -> throw error("Expected an element, found end of file");
        }
        return node;
    }

    static void print(Node node, int depth) {
        Lexer.Token token = node.token;
        String label = switch (token.kind()) {
            case LPAREN -> node instanceof CheckedNumber ? "CheckedNumber" : "List";
            case QUOTE -> "Quote";
            case IDENTIFIER -> "Atom " + token.text();
            case INTEGER -> "Integer " + token.text();
            case REAL -> "Real " + token.text();
            case BOOLEAN -> "Boolean " + token.text();
            case NULL -> "Null";
            default -> throw new IllegalStateException("Unexpected node: " + token.kind());
        };
        System.out.println("  ".repeat(depth) + label + " @" + token.line() + ":" + token.column());
        for (Node child : node.children) {
            print(child, depth + 1);
        }
    }

    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("give a file. example: java -cp out Parser <file.f>");
            System.exit(2);
        }
        try {
            String text = Files.readString(Path.of(args[0]));
            List<Node> nodes = new Parser(Lexer.lex(text)).program();
            System.out.println("Program");
            for (Node node : nodes) {
                print(node, 1);
            }
        } catch (StackOverflowError e) {
            System.err.println("F error: nesting exceeds the Java stack limit");
            System.exit(1);
        } catch (IOException e) {
            System.err.println("F error: cannot read " + args[0]);
            System.exit(1);
        } catch (Lexer.LangError e) {
            System.err.println("F error: " + e.getMessage());
            System.exit(1);
        }
    }
}
