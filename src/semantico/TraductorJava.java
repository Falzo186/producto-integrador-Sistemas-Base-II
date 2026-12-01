import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// ----------------------------------------------------------------------
// TraductorJava: ACCIONES SEMANTICAS DE TRADUCCION (JavaES -> Java).
//
// Es un Visitor con resultado String: cada visitXxx devuelve el codigo
// Java de ese nodo, armado con el codigo de sus hijos (atributo
// sintetizado "codigo"). Es traduccion directa, dirigida por sintaxis:
// cada construccion de JavaES produce la construccion equivalente de
// Java. No se optimiza, no se reordena y no se genera codigo intermedio.
//
// Solo se ejecuta cuando el programa no tiene errores semanticos, por lo
// que puede asumir un arbol correcto y ya decorado.
//
// DECISIONES (Java tiene restricciones que JavaES no tiene):
//  1. Un archivo .java por clase. Java exige que una clase 'public' este
//     en un archivo con su nombre, y un programa JavaES puede tener
//     varias clases 'publico'. Por eso el resultado es un mapa
//     nombreDeArchivo -> contenido.
//  2. Lo GLOBAL (variables y metodos fuera de clase) no existe en Java:
//     se agrupa como miembros 'static' de una clase generada,
//     ProgramaGlobal. Cuando una clase del usuario usa algo global, se
//     escribe calificado: ProgramaGlobal.sumar(...).
//  3. imprimir(x) -> System.out.println(x).
//     leer()      -> JavaESRuntime.leer(), una clase de apoyo minima que
//                    solo se genera si el programa usa leer().
//  4. Punto de entrada: si el programa tiene un metodo global
//     "vacio principal()", se genera el main de Java que lo llama. Sin ese
//     metodo no se genera main: el programa compila pero no se puede ejecutar.
//
// Este traductor NO imprime nada: devuelve el codigo y quien lo llama decide
// (EjecutorJava lo guarda, compila y ejecuta).
// ----------------------------------------------------------------------
public class TraductorJava extends JavaESParserBaseVisitor<String> {

    private static final String SANGRIA = "    "; // 4 espacios por nivel

    private final TablaSimbolos tabla;
    private final ArbolDecorado decorado;
    private int nivel = 0;                   // nivel de sangria actual
    private boolean enClaseDelUsuario;       // false mientras se traduce lo global

    private TraductorJava(TablaSimbolos tabla, ArbolDecorado decorado) {
        this.tabla = tabla;
        this.decorado = decorado;
    }

    /** Nombre del metodo global de JavaES con el que arranca el programa. */
    public static final String PUNTO_DE_ENTRADA = "principal";

    /** Hay punto de entrada si existe el metodo global "vacio principal()" sin parametros. */
    public static boolean tienePuntoDeEntrada(TablaSimbolos tabla) {
        for (SimboloMetodo m : tabla.envoltorio.metodosLlamados(PUNTO_DE_ENTRADA)) {
            if (m.tiposParametros.isEmpty() && m.tipoRetorno.es(Tipo.Categoria.VACIO)) {
                return true;
            }
        }
        return false;
    }

    /** Traduce el programa completo. Devuelve nombre de archivo -> codigo Java. */
    public static Map<String, String> traducir(JavaESParser.ProgramaContext programa, TablaSimbolos tabla,
                                               ArbolDecorado decorado) {
        return new TraductorJava(tabla, decorado).traducirPrograma(programa);
    }

    private Map<String, String> traducirPrograma(JavaESParser.ProgramaContext programa) {
        Map<String, String> archivos = new LinkedHashMap<>();
        String paquete = "";
        StringBuilder importaciones = new StringBuilder();
        for (JavaESParser.ElementoGlobalContext e : programa.elementoGlobal()) {
            if (e.paqueteDecl() != null) {
                paquete = "package " + e.paqueteDecl().rutaCalificada().getText() + ";\n\n";
            } else if (e.importacionDecl() != null) {
                importaciones.append("import ").append(e.importacionDecl().rutaCalificada().getText()).append(";\n");
            }
        }
        if (importaciones.length() > 0) {
            importaciones.append("\n");
        }
        String cabecera = paquete + importaciones; // se repite en cada archivo generado

        StringBuilder globales = new StringBuilder();
        for (JavaESParser.ElementoGlobalContext e : programa.elementoGlobal()) {
            if (e.claseDecl() != null) {
                enClaseDelUsuario = true;
                nivel = 0;
                archivos.put(e.claseDecl().IDENTIFICADOR().getText() + ".java", cabecera + visit(e.claseDecl()));
            } else if (e.declaracionGlobal() != null) {
                enClaseDelUsuario = false;
                nivel = 1;
                globales.append(sangria()).append(declaracion(e.declaracionGlobal().declaracionVariable(), true)).append("\n");
            } else if (e.metodoDecl() != null) {
                enClaseDelUsuario = false;
                nivel = 1;
                if (globales.length() > 0) {
                    globales.append("\n");
                }
                globales.append(metodo(e.metodoDecl(), true));
            }
        }
        if (tienePuntoDeEntrada(tabla)) {
            globales.append("\n")
                .append(SANGRIA).append("public static void main(String[] args) {\n")
                .append(SANGRIA).append(SANGRIA).append(PUNTO_DE_ENTRADA).append("();\n")
                .append(SANGRIA).append("}\n");
        }
        if (globales.length() > 0) {
            archivos.put(TablaSimbolos.NOMBRE_ENVOLTORIO + ".java",
                cabecera + "public class " + TablaSimbolos.NOMBRE_ENVOLTORIO + " {\n" + globales + "}\n");
        }
        if (decorado.usaLeer) {
            archivos.put(TablaSimbolos.NOMBRE_APOYO + ".java", paquete + codigoDeApoyo());
        }
        return archivos;
    }

    // Clase de apoyo para leer(): una linea de la entrada estandar como cadena
    // ("" si la entrada se acabo). Se usa el nombre completo java.util.Scanner
    // para no depender de ninguna importacion.
    private String codigoDeApoyo() {
        return "public final class " + TablaSimbolos.NOMBRE_APOYO + " {\n"
            + SANGRIA + "private static final java.util.Scanner ENTRADA = new java.util.Scanner(System.in);\n\n"
            + SANGRIA + "private " + TablaSimbolos.NOMBRE_APOYO + "() {\n"
            + SANGRIA + "}\n\n"
            + SANGRIA + "public static String leer() {\n"
            + SANGRIA + SANGRIA + "return ENTRADA.hasNextLine() ? ENTRADA.nextLine() : \"\";\n"
            + SANGRIA + "}\n"
            + "}\n";
    }

    private String sangria() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < nivel; i++) {
            sb.append(SANGRIA);
        }
        return sb.toString();
    }

    // ======================================================================
    // Declaraciones
    // ======================================================================

    @Override
    public String visitClaseDecl(JavaESParser.ClaseDeclContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append(modificadores(ctx.modificadores(), false)).append("class ").append(ctx.IDENTIFICADOR().getText()).append(" {\n");
        nivel++;
        boolean primero = true;
        for (JavaESParser.MiembroClaseContext m : ctx.miembroClase()) {
            if (m.declaracionVariable() != null) {
                sb.append(sangria()).append(declaracion(m.declaracionVariable(), false)).append("\n");
            } else {
                if (!primero) {
                    sb.append("\n");
                }
                sb.append(metodo(m.metodoDecl(), false));
            }
            primero = false;
        }
        nivel--;
        return sb.append("}\n").toString();
    }

    // publico -> public, etc. A lo global se le agrega 'static' (si el usuario
    // no lo escribio ya) porque pasa a ser miembro de la clase envoltorio.
    private String modificadores(JavaESParser.ModificadoresContext ctx, boolean esGlobal) {
        StringBuilder sb = new StringBuilder();
        boolean tieneStatic = false;
        if (ctx != null) {
            for (JavaESParser.ModificadorContext m : ctx.modificador()) {
                String java;
                switch (m.getText()) {
                    case "publico": java = "public"; break;
                    case "privado": java = "private"; break;
                    case "protegido": java = "protected"; break;
                    case "estatico": java = "static"; tieneStatic = true; break;
                    default: java = "final";
                }
                sb.append(java).append(" ");
            }
        }
        if (esGlobal && !tieneStatic) {
            sb.append("static ");
        }
        return sb.toString();
    }

    @Override
    public String visitTipo(JavaESParser.TipoContext ctx) {
        JavaESParser.TipoPrimitivoContext p = ctx.tipoPrimitivo();
        if (p == null) {
            return ctx.IDENTIFICADOR().getText(); // nombre de clase: igual en Java
        }
        if (p.ENTERO_TIPO() != null) return Tipo.ENTERO.enJava();
        if (p.DECIMAL_TIPO() != null) return Tipo.DECIMAL.enJava();
        if (p.CADENA_TIPO() != null) return Tipo.CADENA.enJava();
        if (p.BOOLEANO_TIPO() != null) return Tipo.BOOLEANO.enJava();
        if (p.CARACTER_TIPO() != null) return Tipo.CARACTER.enJava();
        return Tipo.VACIO.enJava();
    }

    /** Declaracion de atributo, global o local: "modificadores tipo a = 1, b;" */
    private String declaracion(JavaESParser.DeclaracionVariableContext ctx, boolean esGlobal) {
        return modificadores(ctx.modificadores(), esGlobal) + visit(ctx.tipo()) + " "
            + declaradores(ctx.variablesDeclaradas()) + ";";
    }

    private String declaradores(JavaESParser.VariablesDeclaradasContext ctx) {
        List<String> partes = new ArrayList<>();
        for (JavaESParser.VariableDeclaradaContext v : ctx.variableDeclarada()) {
            String texto = v.IDENTIFICADOR().getText();
            SimboloVariable simbolo = decorado.variableDe(v);
            if (v.expresion() != null) {
                texto += " = " + visit(v.expresion());
            } else if (simbolo != null && simbolo.clase == SimboloVariable.Clase.LOCAL && !simbolo.esFinal()) {
                // Java exige que una local tenga valor antes de leerse. En JavaES eso
                // es solo una advertencia, asi que a las locales declaradas sin valor
                // se les da el valor por defecto de su tipo para que el Java compile.
                // (No aplica a 'final': ahi el valor debe darlo el programa una vez.)
                texto += " = " + simbolo.tipo.valorPorDefectoEnJava();
            }
            partes.add(texto);
        }
        return String.join(", ", partes);
    }

    private String metodo(JavaESParser.MetodoDeclContext ctx, boolean esGlobal) {
        List<String> parametros = new ArrayList<>();
        if (ctx.parametros() != null) {
            for (JavaESParser.ParametroContext p : ctx.parametros().parametro()) {
                parametros.add(visit(p.tipo()) + " " + p.IDENTIFICADOR().getText());
            }
        }
        return sangria() + modificadores(ctx.modificadores(), esGlobal) + visit(ctx.tipo()) + " "
            + ctx.IDENTIFICADOR().getText() + "(" + String.join(", ", parametros) + ") " + visit(ctx.bloque()) + "\n";
    }

    // ======================================================================
    // Instrucciones: cada una devuelve sus lineas completas, con sangria
    // ======================================================================

    /** Un bloque "{ ... }" SIN sangria inicial ni salto final (los pone quien lo usa). */
    @Override
    public String visitBloque(JavaESParser.BloqueContext ctx) {
        return "{\n" + instrucciones(ctx.instruccion()) + sangria() + "}";
    }

    private String instrucciones(List<JavaESParser.InstruccionContext> lista) {
        StringBuilder sb = new StringBuilder();
        nivel++;
        for (JavaESParser.InstruccionContext i : lista) {
            sb.append(visit(i));
        }
        nivel--;
        return sb.toString();
    }

    @Override
    public String visitVarLocalDecl(JavaESParser.VarLocalDeclContext ctx) {
        return sangria() + declaracion(ctx.declaracionVariable(), false) + "\n";
    }

    @Override
    public String visitInstruccion_if(JavaESParser.Instruccion_ifContext ctx) {
        String codigo = sangria() + "if (" + visit(ctx.expresion()) + ") " + visit(ctx.bloque(0));
        if (ctx.bloque().size() > 1) {
            codigo += " else " + visit(ctx.bloque(1));
        }
        return codigo + "\n";
    }

    @Override
    public String visitInstruccion_while(JavaESParser.Instruccion_whileContext ctx) {
        return sangria() + "while (" + visit(ctx.expresion()) + ") " + visit(ctx.bloque()) + "\n";
    }

    @Override
    public String visitInstruccion_doWhile(JavaESParser.Instruccion_doWhileContext ctx) {
        return sangria() + "do " + visit(ctx.bloque()) + " while (" + visit(ctx.expresion()) + ");\n";
    }

    @Override
    public String visitInstruccion_for(JavaESParser.Instruccion_forContext ctx) {
        String inicio = "";
        JavaESParser.ForInicializacionContext ini = ctx.forInicializacion();
        if (ini != null && ini.declaracionFor() != null) {
            inicio = visit(ini.declaracionFor().tipo()) + " " + declaradores(ini.declaracionFor().variablesDeclaradas());
        } else if (ini != null) {
            inicio = unir(ini.listaExpresiones().expresion());
        }
        JavaESParser.ExpresionContext condicion = UtilArbol.condicionDelPara(ctx);
        JavaESParser.ExpresionContext actualizacion = UtilArbol.actualizacionDelPara(ctx);
        return sangria() + "for (" + inicio + ";"
            + (condicion == null ? "" : " " + visit(condicion)) + ";"
            + (actualizacion == null ? "" : " " + visit(actualizacion)) + ") " + visit(ctx.bloque()) + "\n";
    }

    @Override
    public String visitInstruccion_switch(JavaESParser.Instruccion_switchContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append(sangria()).append("switch (").append(visit(ctx.expresion())).append(") {\n");
        nivel++;
        for (JavaESParser.CasoSwitchContext caso : ctx.casoSwitch()) {
            sb.append(sangria()).append("case ").append(visit(caso.expresion())).append(":").append(grupoDeCaso(caso.instruccion()));
        }
        if (ctx.defectoSwitch() != null) {
            sb.append(sangria()).append("default:").append(grupoDeCaso(ctx.defectoSwitch().instruccion()));
        }
        nivel--;
        return sb.append(sangria()).append("}\n").toString();
    }

    // En JavaES cada 'caso' tiene su propio ambito (ver AnalizadorSemantico).
    // Para conservarlo en Java, sus instrucciones se encierran entre llaves.
    // Las llaves no cambian el comportamiento: 'break' y la caida al caso
    // siguiente funcionan igual.
    private String grupoDeCaso(List<JavaESParser.InstruccionContext> lista) {
        if (lista.isEmpty()) {
            return "\n";
        }
        return " {\n" + instrucciones(lista) + sangria() + "}\n";
    }

    @Override
    public String visitInstruccion_tryCatch(JavaESParser.Instruccion_tryCatchContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append(sangria()).append("try ").append(visit(ctx.bloque()));
        for (JavaESParser.CapturarSecuenciaContext c : ctx.capturarSecuencias().capturarSecuencia()) {
            sb.append(" catch (").append(visit(c.parametro().tipo())).append(" ")
                .append(c.parametro().IDENTIFICADOR().getText()).append(") ").append(visit(c.bloque()));
        }
        if (ctx.finalmenteSecuencia() != null) {
            sb.append(" finally ").append(visit(ctx.finalmenteSecuencia().bloque()));
        }
        return sb.append("\n").toString();
    }

    @Override
    public String visitInstruccion_return(JavaESParser.Instruccion_returnContext ctx) {
        return sangria() + "return" + (ctx.expresion() == null ? "" : " " + visit(ctx.expresion())) + ";\n";
    }

    @Override
    public String visitInstruccion_break(JavaESParser.Instruccion_breakContext ctx) {
        return sangria() + "break;\n";
    }

    @Override
    public String visitInstruccion_continue(JavaESParser.Instruccion_continueContext ctx) {
        return sangria() + "continue;\n";
    }

    @Override
    public String visitInstruccion_simple(JavaESParser.Instruccion_simpleContext ctx) {
        if (ctx.bloque() != null) {
            return sangria() + visit(ctx.bloque()) + "\n";
        }
        return sangria() + visit(ctx.expresion()) + ";\n";
    }

    // ======================================================================
    // Expresiones. La gramatica de JavaES tiene la misma precedencia y
    // asociatividad que Java, asi que basta traducir cada nodo en su sitio:
    // no hace falta agregar ni quitar parentesis.
    // ======================================================================

    @Override
    public String visitExpresion(JavaESParser.ExpresionContext ctx) {
        return visit(ctx.asignacion());
    }

    @Override
    public String visitAsignacion(JavaESParser.AsignacionContext ctx) {
        if (ctx.operadorAsignacion() == null) {
            return visit(ctx.logicoOr());
        }
        return visit(ctx.logicoOr()) + " " + ctx.operadorAsignacion().getText() + " " + visit(ctx.asignacion());
    }

    /** operando (OPERADOR operando)*: los operadores son los mismos en Java; se separan con espacios. */
    private String cadenaBinaria(ParserRuleContext ctx) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ctx.getChildCount(); i++) {
            ParseTree hijo = ctx.getChild(i);
            if (hijo instanceof TerminalNode) {
                sb.append(" ").append(hijo.getText()).append(" ");
            } else {
                sb.append(visit(hijo));
            }
        }
        return sb.toString();
    }

    @Override
    public String visitLogicoOr(JavaESParser.LogicoOrContext ctx) { return cadenaBinaria(ctx); }

    @Override
    public String visitLogicoAnd(JavaESParser.LogicoAndContext ctx) { return cadenaBinaria(ctx); }

    @Override
    public String visitIgualdad(JavaESParser.IgualdadContext ctx) { return cadenaBinaria(ctx); }

    @Override
    public String visitRelacion(JavaESParser.RelacionContext ctx) { return cadenaBinaria(ctx); }

    @Override
    public String visitSuma(JavaESParser.SumaContext ctx) { return cadenaBinaria(ctx); }

    @Override
    public String visitProducto(JavaESParser.ProductoContext ctx) { return cadenaBinaria(ctx); }

    @Override
    public String visitUnaria(JavaESParser.UnariaContext ctx) {
        StringBuilder sb = new StringBuilder();
        String anterior = "";
        for (int i = 0; i < ctx.getChildCount() - 1; i++) {
            String op = ctx.getChild(i).getText();
            // "- -x" no debe quedar pegado como "--x" (seria otro operador).
            if (!anterior.isEmpty() && !anterior.equals("!") && !op.equals("!")) {
                sb.append(" ");
            }
            sb.append(op);
            anterior = op;
        }
        return sb.append(visit(ctx.postfijo())).toString();
    }

    @Override
    public String visitPostfijo(JavaESParser.PostfijoContext ctx) {
        StringBuilder sb = new StringBuilder(visit(ctx.primaria()));
        for (JavaESParser.SufijoContext s : ctx.sufijo()) {
            if (s.argumentos() != null) {
                sb.append(visit(s.argumentos()));
            } else if (s.IDENTIFICADOR() != null) {
                sb.append(".").append(s.IDENTIFICADOR().getText());
            } else {
                sb.append(s.getText()); // ++ o --
            }
        }
        return sb.toString();
    }

    @Override
    public String visitArgumentos(JavaESParser.ArgumentosContext ctx) {
        return "(" + unir(ctx.expresion()) + ")";
    }

    private String unir(List<JavaESParser.ExpresionContext> expresiones) {
        List<String> partes = new ArrayList<>();
        for (JavaESParser.ExpresionContext e : expresiones) {
            partes.add(visit(e));
        }
        return String.join(", ", partes);
    }

    @Override
    public String visitPrimaria(JavaESParser.PrimariaContext ctx) {
        if (ctx.expresion() != null) {
            return "(" + visit(ctx.expresion()) + ")";
        }
        return visit(ctx.getChild(0)); // literal, invocable o nuevaInstancia
    }

    @Override
    public String visitLiteral(JavaESParser.LiteralContext ctx) {
        String texto = ctx.getText();
        if (ctx.ENTERO() != null) {
            // En Java un entero que empieza con 0 es OCTAL (010 vale 8). En JavaES
            // siempre es decimal: se quitan los ceros a la izquierda.
            return new BigInteger(texto).toString();
        }
        if (ctx.CADENA() != null || ctx.CARACTER() != null) {
            return Constantes.literalDeTextoEnJava(texto);
        }
        if (ctx.VERDADERO() != null) return "true";
        if (ctx.FALSO() != null) return "false";
        if (ctx.NULO() != null) return "null";
        return texto; // decimal: mismo formato que un double de Java
    }

    @Override
    public String visitInvocable(JavaESParser.InvocableContext ctx) {
        if (ctx.IMPRIMIR() != null) return "System.out.println";
        if (ctx.LEER() != null) return TablaSimbolos.NOMBRE_APOYO + ".leer";
        if (ctx.ESTE() != null) return "this";
        if (ctx.SUPER() != null) return "super";
        String nombre = ctx.IDENTIFICADOR().getText();
        // Si el nombre se resolvio a una variable o metodo GLOBAL y estamos dentro
        // de una clase del usuario, en Java hay que decir de que clase es.
        Simbolo simbolo = decorado.simboloDe(ctx);
        if (enClaseDelUsuario && simbolo != null && simbolo.propietaria == tabla.envoltorio) {
            return TablaSimbolos.NOMBRE_ENVOLTORIO + "." + nombre;
        }
        return nombre;
    }

    @Override
    public String visitNuevaInstancia(JavaESParser.NuevaInstanciaContext ctx) {
        // JavaES permite "nuevo Persona" sin parentesis; Java los exige.
        return "new " + ctx.IDENTIFICADOR().getText() + (ctx.argumentos() == null ? "()" : visit(ctx.argumentos()));
    }
}
