public class ProgramaGlobal {
    static double operar(int a, int b, char op) {
        switch (op) {
            case '+': {
                return a + b;
            }
            case '-': {
                return a - b;
            }
            case '*': {
                return a * b;
            }
            case '/': {
                if (b != 0) {
                    return a / b;
                }
                return 0;
            }
            default: {
                System.out.println("Operacion no valida");
                return 0;
            }
        }
    }

    static int mayor(int a, int b) {
        if (a > b) {
            return a;
        } else {
            return b;
        }
    }

    static void principal() {
        int x = 10;
        int y = 5;
        int suma = x + y;
        int resta = x - y;
        int producto = x * y;
        System.out.println("Suma: " + suma);
        System.out.println("Resta: " + resta);
        System.out.println("Multiplicacion: " + producto);
        System.out.println("Division: " + operar(x, y, '/'));
        operar(x, y, '?');
        System.out.println("El mayor es " + mayor(x, y));
        double promedio = (x + y) / 2.0;
        System.out.println("Promedio: " + promedio);
    }

    public static void main(String[] args) {
        principal();
    }
}
