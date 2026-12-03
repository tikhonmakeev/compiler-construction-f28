import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Lexer {
    enum Kind { LPAREN, RPAREN, QUOTE, IDENTIFIER, INTEGER, REAL, BOOLEAN, NULL, EOF }

    record Token(Kind kind, String text, int line, int column) {
        public String toString() { return line + ":" + column + " " + kind + " " + text; }
    }

    static class LangError extends RuntimeException {
        LangError(String message) { super(message); }
    }

    static List<Token> lex(String text) {
        text = text.replace("\r\n", "\n").replace('\r', '\n');
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        int line = 1;
        int column = 1;
        while (i < text.length()) {
            int c = text.codePointAt(i);
            if (c == '\n') {
                i++;
                line++;
                column = 1;
                continue;
            }
            if (Character.isWhitespace(c)) {
                i++;
                column++;
                continue;
            }
            // comment
            if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '/') {
                while (i < text.length() && text.charAt(i) != '\n') {
                    i += Character.charCount(text.codePointAt(i));
                    column++;
                }
                continue;
            }
            int start = i;
            int startColumn = column;
            if (c == '(' || c == ')' || c == '\'') {
                Kind kind = Kind.QUOTE;
                if (c == '(') kind = Kind.LPAREN;
                if (c == ')') kind = Kind.RPAREN;
                tokens.add(new Token(kind, Character.toString(c), line, column));
                i++;
                column++;
                continue;
            }
            // name
            if (Character.isLetter(c)) {
                while (i < text.length()) {
                    int letter = text.codePointAt(i);
                    if (!Character.isLetter(letter) && !isDigit(letter)) break;
                    i += Character.charCount(letter);
                    column++;
                }
                String word = text.substring(start, i);
                Kind kind = Kind.IDENTIFIER;
                if (word.equals("true") || word.equals("false")) kind = Kind.BOOLEAN;
                if (word.equals("null")) kind = Kind.NULL;
                tokens.add(new Token(kind, word, line, startColumn));
                continue;
            }
            // number
            boolean signed = (c == '+' || c == '-') && i + 1 < text.length() && isDigit(text.charAt(i + 1));
            if (isDigit(c) || signed) {
                i++;
                column++;
                while (i < text.length() && isDigit(text.charAt(i))) {
                    i++;
                    column++;
                }
                Kind kind = Kind.INTEGER;
                if (i + 1 < text.length() && text.charAt(i) == '.' && isDigit(text.charAt(i + 1))) {
                    kind = Kind.REAL;
                    i++;
                    column++;
                    while (i < text.length() && isDigit(text.charAt(i))) {
                        i++;
                        column++;
                    }
                }
                tokens.add(new Token(kind, text.substring(start, i), line, startColumn));
                continue;
            }
            throw new LangError("Unexpected character '" + Character.toString(c) + "' at " + line + ":" + column);
        }
        tokens.add(new Token(Kind.EOF, "", line, column));
        return tokens;
    }
    static boolean isDigit(int c) {
        return c >= '0' && c <= '9';
    }

    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("give a file. example: java Lexer.java <file.f>");
            System.exit(2);
        }
        String text;
        try {
            text = Files.readString(Path.of(args[0]));
        } catch (IOException e) {
            System.err.println("F error: cannot read " + args[0]);
            System.exit(1);
            return;
        }
        try {
            for (Token token : lex(text)) System.out.println(token);
        } catch (LangError e) {
            System.err.println("F error: " + e.getMessage());
            System.exit(1);
        }
    }
}
