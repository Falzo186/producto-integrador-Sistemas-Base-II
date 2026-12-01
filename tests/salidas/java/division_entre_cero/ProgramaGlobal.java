public class ProgramaGlobal {
    static int dividir(int a, int b) {
        return a / b;
    }

    static void principal() {
        System.out.println("Antes de dividir");
        System.out.println(dividir(10, 0));
    }

    public static void main(String[] args) {
        principal();
    }
}
