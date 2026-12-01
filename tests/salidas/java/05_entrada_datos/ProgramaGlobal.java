public class ProgramaGlobal {
    static int leerEdad() {
        for (int intento = 0; intento < 3; intento++) {
            System.out.println("Escribe tu edad:");
            try {
                return Integer.parseInt(JavaESRuntime.leer());
            } catch (NumberFormatException e) {
                System.out.println("Eso no es un numero, intenta otra vez");
            }
        }
        return 0;
    }

    static void principal() {
        System.out.println("Escribe tu nombre:");
        String nombre = JavaESRuntime.leer();
        int edad = leerEdad();
        String tipo = "menor";
        if (edad >= 18) {
            tipo = "mayor";
        }
        System.out.println("Hola " + nombre + ", tienes " + edad + " y eres " + tipo + " de edad");
    }

    public static void main(String[] args) {
        principal();
    }
}
