public final class JavaESRuntime {
    private static final java.util.Scanner ENTRADA = new java.util.Scanner(System.in);

    private JavaESRuntime() {
    }

    public static String leer() {
        return ENTRADA.hasNextLine() ? ENTRADA.nextLine() : "";
    }
}
