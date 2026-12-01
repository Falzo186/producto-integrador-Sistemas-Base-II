import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// ----------------------------------------------------------------------
// RecolectorDeclaraciones: PRIMER RECORRIDO del analisis semantico.
//
// Solo mira las declaraciones de nivel superior (clases, atributos,
// firmas de metodos, variables y metodos globales, paquete e importar) y
// con ellas llena la TablaSimbolos. NO entra a los cuerpos de los metodos
// ni a los inicializadores: eso lo hace el segundo recorrido, cuando la
// tabla ya esta completa. Gracias a este orden un metodo puede llamar a
// otro declarado mas abajo, o a si mismo (recursion).
//
// Como solo recorre el primer nivel del arbol, usa los accesores
// generados por ANTLR directamente; el Visitor se reserva para los
// recorridos que si bajan por todo el arbol.
//
// Regla anti-cascada: aunque una declaracion tenga un error, su simbolo
// se crea igual, para que usarla despues no produzca "no declarado".
// ----------------------------------------------------------------------
public class RecolectorDeclaraciones {

    private final TablaSimbolos tabla;
    private final ReporteSemantico reporte;
    private final ArbolDecorado decorado;

    public RecolectorDeclaraciones(TablaSimbolos tabla, ReporteSemantico reporte, ArbolDecorado decorado) {
        this.tabla = tabla;
        this.reporte = reporte;
        this.decorado = decorado;
    }

    public void recolectar(JavaESParser.ProgramaContext programa) {
        // El orden importa: primero los nombres de TODAS las clases, porque
        // un atributo o parametro puede ser de una clase declarada despues.
        registrarClases(programa);
        revisarPaqueteEImportaciones(programa);
        registrarMiembros(programa);
    }

    // ---- Paso 1: nombres de clases -------------------------------------

    private void registrarClases(JavaESParser.ProgramaContext programa) {
        for (JavaESParser.ElementoGlobalContext elemento : programa.elementoGlobal()) {
            JavaESParser.ClaseDeclContext ctx = elemento.claseDecl();
            if (ctx == null) {
                continue;
            }
            Token id = ctx.IDENTIFICADOR().getSymbol();
            ReglasDeclaracion.validarNombre(id, "clase", true, reporte);
            Set<String> modificadores = ReglasDeclaracion.validarModificadores(
                ctx.modificadores(), ReglasDeclaracion.Lugar.CLASE, reporte);

            SimboloClase clase = new SimboloClase(id.getText(), id.getLine(), id.getCharPositionInLine() + 1,
                new Ambito(Ambito.Clase.CLASE, tabla.ambitoGlobal), false);
            clase.modificadores.addAll(modificadores);

            SimboloClase previa = tabla.clases.get(clase.nombre);
            if (previa != null) {
                reporte.error(id, "la clase '" + clase.nombre + "' ya fue declarada (primera declaracion en la linea "
                    + previa.linea + ")");
            } else {
                tabla.clases.put(clase.nombre, clase);
            }
            // Aunque sea duplicada, se anota: asi sus miembros tambien se analizan.
            decorado.anotarSimbolo(ctx, clase);
        }
    }

    // ---- Paso 2: paquete e importar --------------------------------------

    // Java exige este orden en un archivo: paquete, luego importaciones,
    // luego declaraciones. JavaES lo permite en cualquier orden, asi que
    // se valida aqui para que la traduccion sea un archivo Java correcto.
    private void revisarPaqueteEImportaciones(JavaESParser.ProgramaContext programa) {
        boolean huboPaquete = false;
        boolean huboDeclaracion = false;
        int indice = 0;
        Map<String, String> rutaPorNombreSimple = new HashMap<>();

        for (JavaESParser.ElementoGlobalContext elemento : programa.elementoGlobal()) {
            if (elemento.paqueteDecl() != null) {
                JavaESParser.PaqueteDeclContext p = elemento.paqueteDecl();
                Token palabra = p.PAQUETE().getSymbol();
                if (huboPaquete) {
                    reporte.error(palabra, "declaracion 'paquete' repetida: un archivo solo puede pertenecer a un paquete");
                } else if (indice > 0) {
                    reporte.error(palabra, "'paquete' debe ser la primera declaracion del archivo");
                }
                huboPaquete = true;
                for (TerminalNode segmento : p.rutaCalificada().IDENTIFICADOR()) {
                    ReglasDeclaracion.validarNombre(segmento.getSymbol(), "paquete", false, reporte);
                }
            } else if (elemento.importacionDecl() != null) {
                revisarImportacion(elemento.importacionDecl(), huboDeclaracion, rutaPorNombreSimple);
            } else {
                huboDeclaracion = true;
            }
            indice++;
        }
    }

    private void revisarImportacion(JavaESParser.ImportacionDeclContext imp, boolean huboDeclaracion,
                                    Map<String, String> rutaPorNombreSimple) {
        if (huboDeclaracion) {
            reporte.error(imp.IMPORTAR().getSymbol(),
                "'importar' debe aparecer antes de las clases, variables y metodos del archivo");
        }
        List<TerminalNode> segmentos = imp.rutaCalificada().IDENTIFICADOR();
        for (TerminalNode segmento : segmentos) {
            if (ReglasDeclaracion.esReservadaDeJava(segmento.getText())) {
                reporte.error(segmento.getSymbol(), "'" + segmento.getText()
                    + "' es una palabra reservada de Java y no puede formar parte de una ruta de importacion");
                return;
            }
        }
        Token ultimo = segmentos.get(segmentos.size() - 1).getSymbol();
        String nombreSimple = ultimo.getText();
        String ruta = imp.rutaCalificada().getText();

        if (segmentos.size() == 1) {
            reporte.error(ultimo, "'importar " + ruta + "' necesita un nombre calificado (paquete.Clase): "
                + "Java no permite importar una clase sin paquete");
            // Se registra igual como tipo externo para no generar "tipo no declarado" despues.
            tabla.importados.putIfAbsent(nombreSimple, Tipo.externo(nombreSimple, null));
            return;
        }
        String rutaPrevia = rutaPorNombreSimple.get(nombreSimple);
        if (rutaPrevia != null) {
            if (rutaPrevia.equals(ruta)) {
                // javac acepta una importacion repetida identica: no es un error, solo sobra.
                reporte.advertencia(ultimo, "importacion repetida de '" + ruta + "'");
            } else {
                reporte.error(ultimo, "ya se importo otra clase con el nombre '" + nombreSimple + "' ('"
                    + rutaPrevia + "'): el nombre seria ambiguo");
            }
            return;
        }
        rutaPorNombreSimple.put(nombreSimple, ruta);
        if (tabla.clases.containsKey(nombreSimple)) {
            reporte.error(ultimo, "la importacion '" + ruta + "' choca con la clase '" + nombreSimple
                + "' declarada en el programa");
            return;
        }
        // Solo podemos confirmar que existen las clases de la biblioteca de Java.
        // Las de otras bibliotecas se aceptan sin verificar (limitacion documentada).
        Class<?> claseJava = null;
        if (ruta.startsWith("java.") || ruta.startsWith("javax.")) {
            claseJava = BibliotecaJava.buscarClase(ruta);
            if (claseJava == null) {
                reporte.error(ultimo, "la clase '" + ruta + "' no existe en la biblioteca de Java");
            }
        }
        tabla.importados.put(nombreSimple, Tipo.externo(nombreSimple, claseJava));
    }

    // ---- Paso 3: atributos, metodos y globales ---------------------------

    private void registrarMiembros(JavaESParser.ProgramaContext programa) {
        for (JavaESParser.ElementoGlobalContext elemento : programa.elementoGlobal()) {
            if (elemento.claseDecl() != null) {
                SimboloClase clase = (SimboloClase) decorado.simboloDe(elemento.claseDecl());
                for (JavaESParser.MiembroClaseContext miembro : elemento.claseDecl().miembroClase()) {
                    if (miembro.declaracionVariable() != null) {
                        registrarVariables(miembro.declaracionVariable(), clase, SimboloVariable.Clase.ATRIBUTO);
                    } else {
                        registrarMetodo(miembro.metodoDecl(), clase);
                    }
                }
            } else if (elemento.declaracionGlobal() != null) {
                registrarVariables(elemento.declaracionGlobal().declaracionVariable(), tabla.envoltorio,
                    SimboloVariable.Clase.GLOBAL);
            } else if (elemento.metodoDecl() != null) {
                registrarMetodo(elemento.metodoDecl(), tabla.envoltorio);
            }
        }
    }

    /** Atributos de una clase o variables globales (comparten forma: declaracionVariable). */
    private void registrarVariables(JavaESParser.DeclaracionVariableContext decl, SimboloClase clase,
                                    SimboloVariable.Clase categoria) {
        Set<String> modificadores = ReglasDeclaracion.validarModificadores(
            decl.modificadores(), ReglasDeclaracion.Lugar.MIEMBRO, reporte);
        Tipo tipo = tabla.resolverTipo(decl.tipo(), reporte);
        if (tipo.es(Tipo.Categoria.VACIO)) {
            reporte.error(decl.tipo(), "'vacio' no puede ser el tipo de una variable: solo es valido como tipo de retorno de un metodo");
            tipo = Tipo.ERROR;
        }
        boolean esAtributo = categoria == SimboloVariable.Clase.ATRIBUTO;

        for (JavaESParser.VariableDeclaradaContext v : decl.variablesDeclaradas().variableDeclarada()) {
            Token id = v.IDENTIFICADOR().getSymbol();
            ReglasDeclaracion.validarNombre(id, esAtributo ? "atributo" : "variable", false, reporte);

            SimboloVariable simbolo = new SimboloVariable(id.getText(), tipo, categoria,
                id.getLine(), id.getCharPositionInLine() + 1);
            simbolo.modificadores.addAll(modificadores);
            simbolo.propietaria = clase;
            simbolo.tieneInicializador = v.expresion() != null;
            simbolo.posicion = id.getTokenIndex();

            SimboloVariable previo = clase.atributos.buscarAqui(simbolo.nombre);
            if (previo != null) {
                reporte.error(id, (esAtributo ? "el atributo '" : "la variable global '") + simbolo.nombre
                    + "' ya fue declarad" + (esAtributo ? "o" : "a") + " (primera declaracion en la linea " + previo.linea + ")");
                simbolo.esDuplicado = true; // se conserva la primera; esta solo sirve para revisar su inicializador
            } else {
                clase.atributos.declarar(simbolo);
            }
            // Un 'final' debe recibir valor exactamente una vez. Sin constructores
            // ni bloques de inicializacion, el unico lugar posible es la declaracion.
            if (simbolo.esFinal() && !simbolo.tieneInicializador) {
                reporte.error(id, (esAtributo ? "el atributo" : "la variable global") + " 'final' '" + simbolo.nombre
                    + "' debe inicializarse en su declaracion: JavaES no tiene constructores donde darle valor");
            }
            decorado.anotarSimbolo(v, simbolo);
        }
    }

    private void registrarMetodo(JavaESParser.MetodoDeclContext ctx, SimboloClase clase) {
        Set<String> modificadores = ReglasDeclaracion.validarModificadores(
            ctx.modificadores(), ReglasDeclaracion.Lugar.MIEMBRO, reporte);
        Tipo retorno = tabla.resolverTipo(ctx.tipo(), reporte);
        Token id = ctx.IDENTIFICADOR().getSymbol();
        ReglasDeclaracion.validarNombre(id, "metodo", false, reporte);

        SimboloMetodo metodo = new SimboloMetodo(id.getText(), retorno, id.getLine(), id.getCharPositionInLine() + 1);
        metodo.modificadores.addAll(modificadores);
        metodo.propietaria = clase;

        boolean firmaConError = false;
        if (ctx.parametros() != null) {
            for (JavaESParser.ParametroContext p : ctx.parametros().parametro()) {
                Tipo tipoParametro = tabla.resolverTipo(p.tipo(), reporte);
                if (tipoParametro.es(Tipo.Categoria.VACIO)) {
                    reporte.error(p.tipo(), "'vacio' no puede ser el tipo de un parametro");
                    tipoParametro = Tipo.ERROR;
                }
                firmaConError = firmaConError || tipoParametro.es(Tipo.Categoria.ERROR);
                metodo.tiposParametros.add(tipoParametro);
            }
        }
        decorado.anotarSimbolo(ctx, metodo);

        // Duplicado = misma firma (nombre + tipos de parametros). Distinto tipo
        // de retorno NO lo salva; distinta lista de parametros SI (sobrecarga).
        // Si la firma ya tiene un tipo erroneo no se compara: seria un error derivado.
        SimboloMetodo duplicadoDe = null;
        if (!firmaConError) {
            for (SimboloMetodo otro : clase.metodosLlamados(metodo.nombre)) {
                if (otro.mismaFirma(metodo)) {
                    duplicadoDe = otro;
                }
            }
        }
        if (duplicadoDe != null) {
            reporte.error(id, "el metodo '" + metodo.firma() + "' ya fue declarado"
                + (clase.esEnvoltorio ? "" : " en la clase '" + clase.nombre + "'")
                + " (primera declaracion en la linea " + duplicadoDe.linea + ")");
        } else {
            clase.agregarMetodo(metodo);
        }
        revisarChoqueConObject(metodo, id, clase);
    }

    // Toda clase de Java hereda de Object metodos como toString() o equals().
    // Un metodo de JavaES con esa misma firma los REDEFINE al traducir, y
    // Java impone condiciones para redefinir (no reducir visibilidad, mismo
    // tipo de retorno, no estatico). Si no se cumplen, javac rechaza el
    // codigo generado; se detecta aqui con un mensaje claro.
    private void revisarChoqueConObject(SimboloMetodo metodo, Token id, SimboloClase clase) {
        String n = metodo.nombre;
        int cantidad = metodo.tiposParametros.size();
        List<String> sinParametros = Arrays.asList("toString", "hashCode", "getClass", "notify", "notifyAll",
            "wait", "clone", "finalize");
        boolean coincide = (cantidad == 0 && sinParametros.contains(n))
            || (n.equals("equals") && cantidad == 1 && metodo.tiposParametros.get(0).claseJava == Object.class);
        if (!coincide) {
            return;
        }
        String firma = "'" + metodo.firma() + "'";
        if (clase.esEnvoltorio) {
            reporte.error(id, "un metodo global no puede llamarse " + firma + ": al traducir seria un metodo estatico "
                + "que choca con el metodo del mismo nombre que toda clase de Java hereda de Object");
            return;
        }
        if (Arrays.asList("getClass", "notify", "notifyAll", "wait").contains(n)) {
            reporte.error(id, "no se puede declarar " + firma + ": Java no permite redefinir ese metodo heredado de Object");
            return;
        }
        if (metodo.esEstatico()) {
            reporte.error(id, "el metodo " + firma + " no puede ser 'estatico': redefine un metodo de instancia heredado de Object");
            return;
        }
        Tipo r = metodo.tipoRetorno;
        boolean publico = metodo.esPublico();
        switch (n) {
            case "toString":
                if (!publico || !(r.equals(Tipo.CADENA) || r.esIndeterminado())) {
                    reporte.error(id, "el metodo " + firma + " redefine el de Object: debe declararse 'publico' y retornar 'cadena'");
                }
                break;
            case "hashCode":
                if (!publico || !(r.equals(Tipo.ENTERO) || r.esIndeterminado())) {
                    reporte.error(id, "el metodo " + firma + " redefine el de Object: debe declararse 'publico' y retornar 'entero'");
                }
                break;
            case "equals":
                if (!publico || !(r.equals(Tipo.BOOLEANO) || r.esIndeterminado())) {
                    reporte.error(id, "el metodo " + firma + " redefine el de Object: debe declararse 'publico' y retornar 'booleano'");
                }
                break;
            case "clone":
                if (!(publico || metodo.esProtegido()) || r.esPrimitivo() || r.es(Tipo.Categoria.VACIO)) {
                    reporte.error(id, "el metodo " + firma + " redefine el de Object: debe ser 'publico' o 'protegido' y retornar un objeto");
                }
                break;
            default: // finalize
                if (!(publico || metodo.esProtegido()) || !(r.es(Tipo.Categoria.VACIO) || r.esIndeterminado())) {
                    reporte.error(id, "el metodo " + firma + " redefine el de Object: debe ser 'publico' o 'protegido' y retornar 'vacio'");
                }
        }
    }
}
