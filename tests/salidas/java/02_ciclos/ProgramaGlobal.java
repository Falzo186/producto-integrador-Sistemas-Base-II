public class ProgramaGlobal {
    static boolean esPrimo(int n) {
        if (n < 2) {
            return false;
        }
        for (int d = 2; d * d <= n; d++) {
            if (n % d == 0) {
                return false;
            }
        }
        return true;
    }

    static int fibonacci(int n) {
        if (n < 2) {
            return n;
        }
        return fibonacci(n - 1) + fibonacci(n - 2);
    }

    static void principal() {
        int suma = 0;
        for (int i = 1; i <= 10; i++) {
            if (i % 2 != 0) {
                continue;
            }
            suma += i;
        }
        System.out.println("Suma de pares: " + suma);
        String primos = "";
        int numero = 0;
        while (true) {
            numero++;
            if (numero > 30) {
                break;
            }
            if (esPrimo(numero)) {
                primos += " " + numero;
            }
        }
        System.out.println("Primos hasta 30:" + primos);
        int factorial = 1;
        int k = 1;
        while (k <= 6) {
            factorial *= k;
            k++;
        }
        System.out.println("Factorial de 6: " + factorial);
        String cuenta = "";
        int c = 3;
        do {
            cuenta += " " + c;
            c--;
        } while (c > 0);
        System.out.println("Cuenta regresiva:" + cuenta);
        System.out.println("Fibonacci de 15: " + fibonacci(15));
    }

    public static void main(String[] args) {
        principal();
    }
}
