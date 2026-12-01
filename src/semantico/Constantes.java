// ----------------------------------------------------------------------
// Constantes: evalua expresiones CONSTANTES (las que Java define en
// JLS 15.29: literales combinados con operadores).
//
// IMPORTANTE - esto NO es optimizacion ni "plegado de constantes": el
// codigo traducido conserva la expresion original tal cual. El valor solo
// se usa para VERIFICAR reglas que Java exige conocer al compilar:
//   - cada 'caso' de un 'cambiar' debe ser constante y no repetirse;
//   - mientras(verdadero) / mientras(falso) cambian que codigo es
//     alcanzable y si un metodo retorna en todos los caminos;
//   - una constante entera que cabe en 'caracter' se puede asignar;
//   - advertir de una division entre cero literal.
//
// Representacion de los valores: Integer (entero), Double (decimal),
// Boolean (booleano), Character (caracter) y String (cadena).
// ----------------------------------------------------------------------
public final class Constantes {

    private Constantes() { }

    // ---- Operadores ----------------------------------------------------

    /** Resultado de "a op b", o null si no es una constante (p. ej. division entera entre cero). */
    public static Object binaria(String op, Object a, Object b) {
        if (a == null || b == null) {
            return null;
        }
        if (a instanceof String || b instanceof String) {
            // Con cadenas solo la concatenacion es constante.
            return op.equals("+") ? texto(a) + texto(b) : null;
        }
        if (a instanceof Boolean && b instanceof Boolean) {
            boolean x = (Boolean) a;
            boolean y = (Boolean) b;
            switch (op) {
                case "&&": return x && y;
                case "||": return x || y;
                case "==": return x == y;
                case "!=": return x != y;
                default: return null;
            }
        }
        if (!esNumero(a) || !esNumero(b)) {
            return null;
        }
        if (a instanceof Double || b instanceof Double) {
            double x = comoDecimal(a);
            double y = comoDecimal(b);
            switch (op) {
                case "+": return x + y;
                case "-": return x - y;
                case "*": return x * y;
                case "/": return x / y;
                case "%": return x % y;
                case "<": return x < y;
                case ">": return x > y;
                case "<=": return x <= y;
                case ">=": return x >= y;
                case "==": return x == y;
                case "!=": return x != y;
                default: return null;
            }
        }
        int x = comoEntero(a);
        int y = comoEntero(b);
        switch (op) {
            case "+": return x + y;
            case "-": return x - y;
            case "*": return x * y;
            // Dividir enteros entre cero lanza una excepcion al ejecutar: no es constante.
            case "/": return y == 0 ? null : (Object) (x / y);
            case "%": return y == 0 ? null : (Object) (x % y);
            case "<": return x < y;
            case ">": return x > y;
            case "<=": return x <= y;
            case ">=": return x >= y;
            case "==": return x == y;
            case "!=": return x != y;
            default: return null;
        }
    }

    /** Resultado de "op a" para los prefijos +, - y !. */
    public static Object unaria(String op, Object a) {
        if (a == null) {
            return null;
        }
        switch (op) {
            case "!":
                return a instanceof Boolean ? (Object) !((Boolean) a) : null;
            case "-":
                if (a instanceof Double) {
                    return -((Double) a);
                }
                return esNumero(a) ? (Object) (-comoEntero(a)) : null;
            case "+":
                if (a instanceof Double) {
                    return a;
                }
                return esNumero(a) ? (Object) comoEntero(a) : null; // caracter se promueve a entero
            default:
                return null;
        }
    }

    /** Convierte la constante al tipo de la variable que la recibe (entero -> decimal, etc.). */
    public static Object convertir(Object c, Tipo destino) {
        if (c == null) {
            return null;
        }
        switch (destino.categoria) {
            case ENTERO:
                return (c instanceof Integer || c instanceof Character) ? (Object) comoEntero(c) : null;
            case DECIMAL:
                return esNumero(c) ? (Object) comoDecimal(c) : null;
            case CARACTER:
                if (c instanceof Character) {
                    return c;
                }
                return (c instanceof Integer && cabeEnCaracter((Integer) c)) ? (Object) (char) (int) (Integer) c : null;
            case BOOLEANO:
                return c instanceof Boolean ? c : null;
            case CADENA:
                return c instanceof String ? c : null;
            default:
                return null;
        }
    }

    public static boolean cabeEnCaracter(int valor) {
        return valor >= 0 && valor <= 65535;
    }

    public static boolean esNumero(Object c) {
        return c instanceof Integer || c instanceof Double || c instanceof Character;
    }

    /** Valor entero de una constante entera o de caracter. */
    public static int comoEntero(Object c) {
        return c instanceof Character ? (int) (Character) c : (Integer) c;
    }

    private static double comoDecimal(Object c) {
        return c instanceof Double ? (Double) c : (double) comoEntero(c);
    }

    private static String texto(Object c) {
        return String.valueOf(c); // misma conversion a texto que hace Java al concatenar
    }

    // ---- Literales de texto --------------------------------------------

    // El lexer de JavaES acepta '\' seguido de CUALQUIER caracter, pero Java
    // solo conoce ciertas secuencias de escape. Si dejaramos pasar "\q", el
    // Java traducido no compilaria: por eso se valida aqui.
    //
    // Devuelve el texto real (sin comillas y con los escapes resueltos). Si
    // hay una secuencia invalida devuelve null y deja la explicacion en
    // 'error' (un arreglo de 1 posicion que hace de parametro de salida).
    public static String valorDeTexto(String lexema, String[] error) {
        String contenido = lexema.substring(1, lexema.length() - 1); // quitar comillas
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < contenido.length()) {
            char c = contenido.charAt(i);
            if (c != '\\') {
                sb.append(c);
                i++;
                continue;
            }
            if (i + 1 >= contenido.length()) {
                error[0] = "barra invertida sin caracter de escape";
                return null;
            }
            char e = contenido.charAt(i + 1);
            switch (e) {
                case 'b': sb.append('\b'); i += 2; break;
                case 't': sb.append('\t'); i += 2; break;
                case 'n': sb.append('\n'); i += 2; break;
                case 'f': sb.append('\f'); i += 2; break;
                case 'r': sb.append('\r'); i += 2; break;
                case 's': sb.append(' '); i += 2; break;
                case '"': sb.append('"'); i += 2; break;
                case '\'': sb.append('\''); i += 2; break;
                case '\\': sb.append('\\'); i += 2; break;
                case 'u': {
                    int j = i + 1;
                    while (j < contenido.length() && contenido.charAt(j) == 'u') {
                        j++; // Java admite varias 'u' seguidas
                    }
                    if (j + 4 > contenido.length() || !esHex(contenido, j, 4)) {
                        error[0] = "secuencia de escape unicode incompleta: '\\u' debe ir seguido de 4 digitos hexadecimales";
                        return null;
                    }
                    sb.append((char) Integer.parseInt(contenido.substring(j, j + 4), 16));
                    i = j + 4;
                    break;
                }
                default:
                    if (e >= '0' && e <= '7') {
                        // Escape octal de Java: hasta 3 digitos si empieza en 0-3; si no, hasta 2.
                        int max = e <= '3' ? 3 : 2;
                        int j = i + 1;
                        int valor = 0;
                        while (j < contenido.length() && j < i + 1 + max
                                && contenido.charAt(j) >= '0' && contenido.charAt(j) <= '7') {
                            valor = valor * 8 + (contenido.charAt(j) - '0');
                            j++;
                        }
                        sb.append((char) valor);
                        i = j;
                    } else {
                        error[0] = "secuencia de escape '\\" + new String(Character.toChars(contenido.codePointAt(i + 1)))
                            + "' no valida en Java";
                        return null;
                    }
            }
        }
        return sb.toString();
    }

    private static boolean esHex(String s, int desde, int cuantos) {
        for (int k = desde; k < desde + cuantos; k++) {
            if (Character.digit(s.charAt(k), 16) < 0) {
                return false;
            }
        }
        return true;
    }

    // Accion de traduccion de un literal de cadena/caracter: se copia igual,
    // salvo un caso peligroso. Java resuelve los escapes \\uXXXX ANTES de
    // analizar el programa, asi que "\\u000a" (salto de linea) o "\\u0022"
    // (comilla) romperian el literal. Esos pocos se cambian por su escape
    // equivalente (\n, \", ...), que significa lo mismo y si compila.
    public static String literalDeTextoEnJava(String lexema) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < lexema.length()) {
            char c = lexema.charAt(i);
            if (c != '\\' || i + 1 >= lexema.length()) {
                sb.append(c);
                i++;
                continue;
            }
            if (lexema.charAt(i + 1) != 'u') {
                sb.append(c).append(lexema.charAt(i + 1)); // escape normal: se copia el par completo
                i += 2;
                continue;
            }
            int j = i + 1;
            while (j < lexema.length() && lexema.charAt(j) == 'u') {
                j++;
            }
            if (j + 4 > lexema.length() || !esHex(lexema, j, 4)) {
                // Escape unicode incompleto. No llega aqui en la practica (valorDeTexto
                // ya lo reporto como error, y con errores no se traduce), pero se copia
                // tal cual en vez de fallar: ningun camino debe lanzar una excepcion.
                // (Este comentario no puede escribir la secuencia literal: Java la
                // resuelve antes de compilar, incluso dentro de los comentarios.)
                sb.append(lexema, i, j);
                i = j;
                continue;
            }
            char real = (char) Integer.parseInt(lexema.substring(j, j + 4), 16);
            switch (real) {
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '"': sb.append("\\\""); break;
                case '\'': sb.append("\\'"); break;
                case '\\': sb.append("\\\\"); break;
                default: sb.append(lexema, i, j + 4);
            }
            i = j + 4;
        }
        return sb.toString();
    }
}
