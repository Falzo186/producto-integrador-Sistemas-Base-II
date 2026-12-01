import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.NoSuchElementException;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        while (true) {
            // Ningun fallo al procesar un archivo debe cerrar el programa: se
            // informa y se vuelve al menu.
            try {
                if (!atenderOpcion(sc)) {
                    return;
                }
            } catch (NoSuchElementException e) {
                return; // se cerro la entrada (Ctrl+Z / fin de archivo): no hay mas que leer
            } catch (StackOverflowError e) {
                System.out.println(" El programa tiene demasiados niveles de anidamiento para procesarlo.\n");
            } catch (Exception e) {
                System.out.println(" No se pudo procesar la solicitud: " + e + "\n");
            }
        }
    }

    /** Muestra el menu y atiende una opcion. Devuelve false cuando el usuario pide salir. */
    private static boolean atenderOpcion(Scanner sc) throws IOException {
        System.out.println("================================");
        System.out.println("JAVAES - Analizador Sintáctico");
        System.out.println("==============================");
        System.out.println("1. Ejecutar análisis léxico");
        System.out.println("2. Ejecutar análisis sintáctico");
        System.out.println("3. Mostrar árbol sintáctico");
        System.out.println("4. Ejecutar ejemplo válido");
        System.out.println("5. Ejecutar ejemplo con error");
        System.out.println("6. Ejecutar análisis semántico");
        System.out.println("7. Ejecutar análisis completo (léxico, sintáctico y semántico)");
        System.out.println("8. Traducir a Java, compilar y ejecutar");
        System.out.println("9. Salir");
        System.out.print("Seleccione una opción: ");
        String opcion = sc.nextLine().trim();
        switch (opcion) {
            case "1":
                System.out.print("Ruta de archivo o 0 para ejemplo: ");
                String rutaLex = sc.nextLine().trim();
                if (rutaLex.equals("0")) rutaLex = "tests/valid/01_calculadora.javaes";
                rutaLex = resolverRuta(rutaLex);
                LexerRunner.ejecutarLexico(rutaLex);
                System.out.print("\n¿Desea crear el árbol sintáctico? (1=sí, 2=no): ");
                String opcionArbol = sc.nextLine().trim();
                if (opcionArbol.equals("1")) {
                    ParserRunner.mostrarArbol(rutaLex);
                }
                break;
            case "2":
                System.out.print("Ruta de archivo o 0 para ejemplo: ");
                String rutaSin = sc.nextLine().trim();
                if (rutaSin.equals("0")) rutaSin = "tests/valid/01_calculadora.javaes";
                rutaSin = resolverRuta(rutaSin);
                ParserRunner.ejecutarParser(rutaSin);
                break;
            case "3":
                System.out.print("Ruta de archivo o 0 para ejemplo: ");
                String rutaArb = sc.nextLine().trim();
                if (rutaArb.equals("0")) rutaArb = "tests/valid/01_calculadora.javaes";
                rutaArb = resolverRuta(rutaArb);
                ParserRunner.mostrarArbol(rutaArb);
                break;
            case "4":
                mostrarSubmenEjemplos("Validos", sc);
                break;
            case "5":
                mostrarSubmenEjemplos("Invalidos", sc);
                break;
            case "6":
                System.out.print("Ruta de archivo o 0 para ejemplo: ");
                String rutaSem = sc.nextLine().trim();
                if (rutaSem.equals("0")) rutaSem = "tests/valid/01_calculadora.javaes";
                rutaSem = resolverRuta(rutaSem);
                SemanticRunner.ejecutarSemantico(rutaSem);
                break;
            case "7":
                System.out.print("Ruta de archivo o 0 para ejemplo: ");
                String rutaTodo = sc.nextLine().trim();
                if (rutaTodo.equals("0")) rutaTodo = "tests/valid/01_calculadora.javaes";
                rutaTodo = resolverRuta(rutaTodo);
                SemanticRunner.ejecutarCompleto(rutaTodo);
                break;
            case "8":
                System.out.print("Ruta de archivo o 0 para ejemplo: ");
                String rutaTrad = sc.nextLine().trim();
                if (rutaTrad.equals("0")) rutaTrad = "tests/valid/01_calculadora.javaes";
                rutaTrad = resolverRuta(rutaTrad);
                EjecutorJava.traducirCompilarEjecutar(rutaTrad, sc);
                break;
            case "9":
                System.out.println("Saliendo...");
                sc.close();
                return false;
            default:
                System.out.println("Opción no válida.");
        }
        System.out.println();
        return true;
    }

    private static String resolverRuta(String ruta) {
        // Al arrastrar un archivo a la consola, Windows pone la ruta entre comillas.
        ruta = ruta.replace("\"", "");
        File f = new File(ruta);
        if (f.exists()) return ruta;
        File f2 = new File(".." + File.separator + ruta);
        if (f2.exists()) return f2.getPath();
        File f3 = new File(".." + File.separator + ".." + File.separator + ruta);
        if (f3.exists()) return f3.getPath();
        return ruta; // devolver tal cual, el lector mostrará error si no existe
    }

    private static void mostrarSubmenEjemplos(String tipo, Scanner sc) throws IOException {
        String dirEjemplos = resolverRuta("tests/" + (tipo.equals("Validos") ? "valid" : "invalid"));
        File dir = new File(dirEjemplos);
        
        if (!dir.exists()) {
            System.out.println("Directorio no encontrado: " + dirEjemplos);
            return;
        }
        
        File[] archivos = dir.listFiles((d, name) -> name.endsWith(".javaes"));
        if (archivos == null || archivos.length == 0) {
            System.out.println("No hay ejemplos disponibles en " + tipo);
            return;
        }
        Arrays.sort(archivos);
        
        while (true) {
            System.out.println("\n================================");
            System.out.println("Ejemplos " + tipo);
            System.out.println("================================");
            for (int i = 0; i < archivos.length; i++) {
                System.out.println((i + 1) + ". " + archivos[i].getName());
            }
            System.out.println("0. Volver al menú principal");
            System.out.print("Seleccione un ejemplo: ");
            
            String seleccion = sc.nextLine().trim();
            try {
                int num = Integer.parseInt(seleccion);
                if (num == 0) {
                    break; // Volver al menú principal
                }
                if (num > 0 && num <= archivos.length) {
                    String rutaArchivo = archivos[num - 1].getAbsolutePath();
                    System.out.println("\n--- Ejemplo: " + archivos[num - 1].getName() + " ---");
                    
                    // Analisis lexico, sintactico y semantico (se detiene en la
                    // primera fase que encuentre errores)
                    SemanticRunner.Resultado resultado = SemanticRunner.ejecutarCompleto(rutaArchivo);
                    
                    // Preguntar por árbol sintáctico
                    System.out.print("¿Desea crear el árbol sintáctico?(Esta en Prueba) 1=sí, 2=no: ");
                    String opcionArbol = sc.nextLine().trim();
                    if (opcionArbol.equals("1")) {
                        ParserRunner.mostrarArbol(rutaArchivo);
                    }
                    // Solo un programa sin errores tiene traduccion
                    if (resultado != null && resultado.traduccion != null) {
                        System.out.print("¿Desea traducirlo a Java, compilarlo y ejecutarlo? (1=sí, 2=no): ");
                        if (sc.nextLine().trim().equals("1")) {
                            EjecutorJava.traducirCompilarEjecutar(rutaArchivo, sc);
                        }
                    }
                    System.out.println();
                } else {
                    System.out.println("Opción no válida.");
                }
            } catch (NumberFormatException e) {
                System.out.println("Opción no válida.");
            }
        }
    }
}
