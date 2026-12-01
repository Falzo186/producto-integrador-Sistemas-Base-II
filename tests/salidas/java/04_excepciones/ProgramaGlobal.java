public class ProgramaGlobal {
    static void dividir(int a, int b) {
        try {
            int r = a / b;
            System.out.println(a + " / " + b + " = " + r);
        } catch (ArithmeticException e) {
            System.out.println("No se puede dividir entre cero");
        } finally {
            System.out.println("operacion terminada");
        }
    }

    static void principal() {
        dividir(10, 2);
        dividir(10, 0);
        try {
            int n = Integer.parseInt("abc");
            System.out.println(n);
        } catch (NumberFormatException e) {
            System.out.println("Texto no numerico");
        }
        try {
            String s = "hola";
            System.out.println(s.charAt(20));
        } catch (IndexOutOfBoundsException e) {
            System.out.println("Posicion fuera de la cadena");
        } catch (Exception e) {
            System.out.println("Otro error");
        }
        System.out.println("El programa sigue funcionando");
    }

    public static void main(String[] args) {
        principal();
    }
}
