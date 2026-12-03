# F28

Интерпретатор языка F на Java 21. Лексер и парсер написаны вручную. Интерпретатор вычисляет выражения обходом AST.

## Запуск

Нужен JDK 21. Из корня проекта перейдите в каталог исходников, соберите интерпретатор и запустите калькулятор:

```sh
cd f28
javac -encoding UTF-8 -d out *.java
java -cp out Interpreter run programs/11_calculator.f
```

Калькулятор печатает `<function>` при определении функции и `660.0` при расчёте платежа на человека. Команды в [презентации](submission/F28-final-presentation.pdf) также выполняются из `f28/`.

## Разбор и выполнение

После сборки можно вывести токены, посмотреть исходное дерево, проверить программу, показать оптимизированное дерево и выполнить её:

```sh
java -cp out Lexer demo/zero.f
java -cp out Parser demo/zero.f
java -cp out Interpreter check demo/zero.f
java -cp out Interpreter opt demo/zero.f
java -cp out Interpreter run demo/zero.f
```

В `(plus (minus 3 3) x)` сначала вычисляется ноль. Затем сложение упрощается до проверки числового значения `x`. То же правило работает для `(plus x 0)`. В примере `x = 12`, поэтому программа трижды печатает `12`.

## Тесты

Автотесты используют Python 3 и вызывают `javac` и `java` из PATH. Команды для тестов выполняются из корня репозитория.

```sh
python tests/run_lexer_tests.py
python tests/run_parser_tests.py
python tests/run_interpreter_tests.py
```
