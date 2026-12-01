import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// ----------------------------------------------------------------------
// AnalizadorSemantico: SEGUNDO RECORRIDO. Revisa inicializadores y
// cuerpos de metodos con la tabla de simbolos ya completa:
//   - ambitos: declara locales y resuelve cada nombre a su declaracion;
//   - tipos: calcula el tipo de cada expresion y verifica operadores,
//     asignaciones, argumentos, condiciones y retornos;
//   - decora el arbol (ArbolDecorado) para los recorridos siguientes.
//
// Es un Visitor de ANTLR con resultado Atributos: cada visitXxx de una
// regla de expresion devuelve los atributos SINTETIZADOS de ese nodo
// (tipo, valor constante, si es variable), calculados a partir de los de
// sus hijos. Las instrucciones no producen valor y devuelven null.
//
// Reglas anti-cascada que se aplican en todo el archivo:
//   - una expresion con error tiene tipo ERROR; operar con ERROR no
//     reporta nada mas (el problema ya se dijo una vez);
//   - los operadores cuyo resultado es fijo (&&, ==, <...) devuelven
//     'booleano' aunque sus operandos esten mal, para no arrastrar el
//     error a la condicion que los contiene.
// ----------------------------------------------------------------------
public class AnalizadorSemantico extends JavaESParserBaseVisitor<Atributos> {

    private final TablaSimbolos tabla;
    private final ReporteSemantico reporte;
    private final ArbolDecorado decorado;

    // ---- Contexto: "donde estoy" mientras recorro el arbol ---------------
    private SimboloClase claseActual;      // la clase envoltorio cuando el codigo es global
    private SimboloMetodo metodoActual;    // null dentro del inicializador de un atributo
    private boolean contextoEstatico;      // no hay objeto actual ('este' no existe)
    private Ambito ambito;                 // ambito donde se buscan y declaran variables
    private int nivelBucle;                // cuantos bucles envuelven a la instruccion actual
    private int nivelCambiar;              // cuantos 'cambiar' la envuelven
    private SimboloVariable atributoEnInicializacion; // para detectar referencias adelantadas
    private JavaESParser.InvocableContext destinoDeAsignacion; // nombre a la izquierda de '=': no cuenta como lectura
    private JavaESParser.PostfijoContext llamadaComoInstruccion; // unica llamada que puede ser 'vacio'
    private int llamadasExternas;          // llamadas a codigo de Java que no podemos verificar
    private boolean sobrecargaIncierta;    // la ultima resolucion de sobrecarga no pudo decidir el retorno
    private final List<SimboloVariable> localesDelMetodo = new ArrayList<>();

    public AnalizadorSemantico(TablaSimbolos tabla, ReporteSemantico reporte, ArbolDecorado decorado) {
        this.tabla = tabla;
        this.reporte = reporte;
        this.decorado = decorado;
    }

    // ======================================================================
    // Entrada
    // ======================================================================

    public void analizar(JavaESParser.ProgramaContext programa) {
        // Primero TODOS los inicializadores de atributos y globales, despues
        // los cuerpos. Asi, cuando un metodo usa una constante ('final' con
        // valor conocido) su valor ya esta calculado aunque se declare abajo.
        for (JavaESParser.ElementoGlobalContext e : programa.elementoGlobal()) {
            if (e.declaracionGlobal() != null) {
                analizarInicializadores(e.declaracionGlobal().declaracionVariable(), tabla.envoltorio);
            } else if (e.claseDecl() != null) {
                SimboloClase clase = (SimboloClase) decorado.simboloDe(e.claseDecl());
                for (JavaESParser.MiembroClaseContext m : e.claseDecl().miembroClase()) {
                    if (m.declaracionVariable() != null) {
                        analizarInicializadores(m.declaracionVariable(), clase);
                    }
                }
            }
        }
        for (JavaESParser.ElementoGlobalContext e : programa.elementoGlobal()) {
            if (e.metodoDecl() != null) {
                analizarMetodo(e.metodoDecl(), tabla.envoltorio);
            } else if (e.claseDecl() != null) {
                SimboloClase clase = (SimboloClase) decorado.simboloDe(e.claseDecl());
                for (JavaESParser.MiembroClaseContext m : e.claseDecl().miembroClase()) {
                    if (m.metodoDecl() != null) {
                        analizarMetodo(m.metodoDecl(), clase);
                    }
                }
            }
        }
        avisarPrivadosSinUso(tabla.envoltorio);
        for (SimboloClase clase : tabla.clases.values()) {
            avisarPrivadosSinUso(clase);
        }
    }

    private void analizarInicializadores(JavaESParser.DeclaracionVariableContext decl, SimboloClase clase) {
        for (JavaESParser.VariableDeclaradaContext v : decl.variablesDeclaradas().variableDeclarada()) {
            SimboloVariable simbolo = decorado.variableDe(v);
            if (v.expresion() == null || simbolo == null) {
                continue;
            }
            claseActual = clase;
            metodoActual = null;
            contextoEstatico = simbolo.esEstatico();
            ambito = clase.atributos;
            atributoEnInicializacion = simbolo;
            Atributos valor = visit(v.expresion());
            atributoEnInicializacion = null;
            comprobarAsignacion(simbolo.tipo, valor, v.expresion(), "en la inicializacion de '" + simbolo.nombre + "'");
            registrarConstante(simbolo, valor);
        }
    }

    private void analizarMetodo(JavaESParser.MetodoDeclContext ctx, SimboloClase clase) {
        SimboloMetodo metodo = (SimboloMetodo) decorado.simboloDe(ctx);
        claseActual = clase;
        metodoActual = metodo;
        contextoEstatico = metodo.esEstatico();
        nivelBucle = 0;
        nivelCambiar = 0;
        localesDelMetodo.clear();
        // El ambito del metodo cuelga del de la clase (o del global): por eso un
        // nombre que no es local se busca despues entre atributos y globales.
        ambito = new Ambito(Ambito.Clase.METODO, clase.atributos);

        if (ctx.parametros() != null) {
            List<JavaESParser.ParametroContext> parametros = ctx.parametros().parametro();
            for (int i = 0; i < parametros.size(); i++) {
                Token id = parametros.get(i).IDENTIFICADOR().getSymbol();
                ReglasDeclaracion.validarNombre(id, "parametro", false, reporte);
                SimboloVariable p = new SimboloVariable(id.getText(), metodo.tiposParametros.get(i),
                    SimboloVariable.Clase.PARAMETRO, id.getLine(), id.getCharPositionInLine() + 1);
                p.tieneInicializador = true; // un parametro siempre llega con valor
                if (ambito.buscarAqui(p.nombre) != null) {
                    reporte.error(id, "el parametro '" + p.nombre + "' esta repetido en la lista de parametros");
                    p.esDuplicado = true;
                } else {
                    ambito.declarar(p);
                }
                decorado.anotarSimbolo(parametros.get(i), p);
                localesDelMetodo.add(p);
            }
        }
        visit(ctx.bloque());

        for (SimboloVariable s : localesDelMetodo) {
            if (s.usos == 0 && !s.esDuplicado && !s.esDeCaptura) {
                reporte.advertencia(s, s.clase == SimboloVariable.Clase.PARAMETRO
                    ? "el parametro '" + s.nombre + "' nunca se usa"
                    : "la variable local '" + s.nombre + "' se declara pero nunca se usa");
            }
        }
        ambito = null;
    }

    private void avisarPrivadosSinUso(SimboloClase clase) {
        for (SimboloVariable a : clase.atributos.variables()) {
            if (a.esPrivado() && a.usos == 0) {
                reporte.advertencia(a, a.descripcion() + " 'privado' '" + a.nombre + "' nunca se usa");
            }
        }
        for (List<SimboloMetodo> lista : clase.metodos.values()) {
            for (SimboloMetodo m : lista) {
                if (m.esPrivado() && m.usos == 0) {
                    reporte.advertencia(m, "el metodo 'privado' '" + m.firma() + "' nunca se usa");
                }
            }
        }
    }

    // ======================================================================
    // Instrucciones
    // ======================================================================

    @Override
    public Atributos visitBloque(JavaESParser.BloqueContext ctx) {
        Ambito anterior = ambito;
        ambito = new Ambito(Ambito.Clase.BLOQUE, anterior); // cada { } abre un ambito
        for (JavaESParser.InstruccionContext i : ctx.instruccion()) {
            visit(i);
        }
        ambito = anterior;
        return null;
    }

    @Override
    public Atributos visitVarLocalDecl(JavaESParser.VarLocalDeclContext ctx) {
        JavaESParser.DeclaracionVariableContext d = ctx.declaracionVariable();
        declararLocales(d.modificadores(), d.tipo(), d.variablesDeclaradas());
        return null;
    }

    private void declararLocales(JavaESParser.ModificadoresContext mods, JavaESParser.TipoContext tipoCtx,
                                 JavaESParser.VariablesDeclaradasContext variables) {
        Set<String> modificadores = ReglasDeclaracion.validarModificadores(mods, ReglasDeclaracion.Lugar.LOCAL, reporte);
        Tipo tipo = tabla.resolverTipo(tipoCtx, reporte);
        if (tipo.es(Tipo.Categoria.VACIO)) {
            reporte.error(tipoCtx, "'vacio' no puede ser el tipo de una variable: solo es valido como tipo de retorno de un metodo");
            tipo = Tipo.ERROR;
        }
        for (JavaESParser.VariableDeclaradaContext v : variables.variableDeclarada()) {
            Token id = v.IDENTIFICADOR().getSymbol();
            ReglasDeclaracion.validarNombre(id, "variable", false, reporte);
            SimboloVariable local = new SimboloVariable(id.getText(), tipo, SimboloVariable.Clase.LOCAL,
                id.getLine(), id.getCharPositionInLine() + 1);
            if (modificadores.contains("final")) {
                local.modificadores.add("final");
            }
            local.tieneInicializador = v.expresion() != null;
            declararEnAmbito(local, id, "la variable");
            decorado.anotarSimbolo(v, local);
            localesDelMetodo.add(local);

            // La variable se declara ANTES de revisar su inicializador porque en Java
            // su ambito empieza en su propio nombre: en "entero x = x + 1;" la x de la
            // derecha es la nueva (aun sin valor). El analisis de flujo reporta ese uso.
            if (v.expresion() != null) {
                Atributos valor = visit(v.expresion());
                comprobarAsignacion(tipo, valor, v.expresion(), "en la inicializacion de '" + local.nombre + "'");
                registrarConstante(local, valor);
            }
        }
    }

    // Reglas de Java para declarar una local (o parametro de captura):
    //   - no puede repetirse en el mismo ambito;
    //   - no puede ocultar a otra local o parametro de un ambito envolvente
    //     (ocultar un atributo o una global si esta permitido).
    private void declararEnAmbito(SimboloVariable nueva, Token id, String queEs) {
        SimboloVariable enEsteAmbito = ambito.buscarAqui(nueva.nombre);
        if (enEsteAmbito != null) {
            reporte.error(id, queEs + " '" + nueva.nombre + "' ya fue declarada en este ambito (primera declaracion en la linea "
                + enEsteAmbito.linea + ")");
            nueva.esDuplicado = true; // la tabla conserva la primera
            return;
        }
        SimboloVariable envolvente = ambito.buscarEnMetodo(nueva.nombre);
        if (envolvente != null) {
            reporte.error(id, queEs + " '" + nueva.nombre + "' oculta " + envolvente.descripcionConA()
                + " del mismo nombre declarad" + (envolvente.clase == SimboloVariable.Clase.PARAMETRO ? "o" : "a")
                + " en la linea " + envolvente.linea + ": Java no lo permite");
            nueva.esDuplicado = true;
        }
        ambito.declarar(nueva);
    }

    // Java llama "variable constante" a una 'final' de tipo primitivo o cadena
    // inicializada con una expresion constante: su valor se puede usar en 'caso'.
    private void registrarConstante(SimboloVariable simbolo, Atributos valor) {
        if (simbolo.esFinal() && valor.constante != null
                && (simbolo.tipo.esPrimitivo() || simbolo.tipo.equals(Tipo.CADENA))) {
            simbolo.valorConstante = Constantes.convertir(valor.constante, simbolo.tipo);
        }
    }

    @Override
    public Atributos visitInstruccion_if(JavaESParser.Instruccion_ifContext ctx) {
        comprobarCondicion(ctx.expresion(), "si");
        for (JavaESParser.BloqueContext b : ctx.bloque()) {
            visit(b);
        }
        return null;
    }

    @Override
    public Atributos visitInstruccion_while(JavaESParser.Instruccion_whileContext ctx) {
        comprobarCondicion(ctx.expresion(), "mientras");
        nivelBucle++;
        visit(ctx.bloque());
        nivelBucle--;
        return null;
    }

    @Override
    public Atributos visitInstruccion_doWhile(JavaESParser.Instruccion_doWhileContext ctx) {
        nivelBucle++;
        visit(ctx.bloque());
        nivelBucle--;
        comprobarCondicion(ctx.expresion(), "hacer...mientras");
        return null;
    }

    @Override
    public Atributos visitInstruccion_for(JavaESParser.Instruccion_forContext ctx) {
        Ambito anterior = ambito;
        ambito = new Ambito(Ambito.Clase.BLOQUE, anterior); // la variable del 'para' solo vive en el bucle
        JavaESParser.ForInicializacionContext inicio = ctx.forInicializacion();
        if (inicio != null) {
            if (inicio.declaracionFor() != null) {
                declararLocales(null, inicio.declaracionFor().tipo(), inicio.declaracionFor().variablesDeclaradas());
            } else {
                for (JavaESParser.ExpresionContext e : inicio.listaExpresiones().expresion()) {
                    instruccionExpresion(e);
                }
            }
        }
        JavaESParser.ExpresionContext condicion = UtilArbol.condicionDelPara(ctx);
        if (condicion != null) {
            comprobarCondicion(condicion, "para");
        }
        JavaESParser.ExpresionContext actualizacion = UtilArbol.actualizacionDelPara(ctx);
        if (actualizacion != null) {
            instruccionExpresion(actualizacion);
        }
        nivelBucle++;
        visit(ctx.bloque());
        nivelBucle--;
        ambito = anterior;
        return null;
    }

    @Override
    public Atributos visitInstruccion_switch(JavaESParser.Instruccion_switchContext ctx) {
        Tipo tipo = visit(ctx.expresion()).tipo;
        boolean tipoValido = tipo.equals(Tipo.ENTERO) || tipo.equals(Tipo.CARACTER) || tipo.equals(Tipo.CADENA);
        if (!tipoValido && !tipo.esIndeterminado()) {
            reporte.error(ctx.expresion(), "la expresion de 'cambiar' debe ser 'entero', 'caracter' o 'cadena', pero es '"
                + tipo + "'");
        }
        nivelCambiar++;
        Map<Object, Integer> valoresVistos = new HashMap<>(); // valor del caso -> linea donde aparecio
        for (JavaESParser.CasoSwitchContext caso : ctx.casoSwitch()) {
            revisarEtiquetaDeCaso(caso.expresion(), tipo, tipoValido, valoresVistos);
            visitarGrupoDeCaso(caso.instruccion());
        }
        if (ctx.defectoSwitch() != null) {
            visitarGrupoDeCaso(ctx.defectoSwitch().instruccion());
        }
        nivelCambiar--;
        return null;
    }

    // DECISION DE DISENO: en JavaES cada 'caso' tiene su PROPIO ambito. En
    // Java todo el 'switch' comparte uno, lo que impide declarar la misma
    // variable en dos casos y permite usar en un caso una variable declarada
    // (pero no inicializada) en otro. Para conservar la regla de JavaES, el
    // traductor encierra las instrucciones de cada caso entre llaves.
    private void visitarGrupoDeCaso(List<JavaESParser.InstruccionContext> instrucciones) {
        Ambito anterior = ambito;
        ambito = new Ambito(Ambito.Clase.BLOQUE, anterior);
        for (JavaESParser.InstruccionContext i : instrucciones) {
            visit(i);
        }
        ambito = anterior;
    }

    private void revisarEtiquetaDeCaso(JavaESParser.ExpresionContext e, Tipo tipoCambiar, boolean tipoValido,
                                       Map<Object, Integer> valoresVistos) {
        // Si se hace 'cambiar' sobre un tipo externo, la etiqueta puede ser una
        // constante de enumeracion de Java que no conocemos: no se revisa.
        JavaESParser.InvocableContext nombre = UtilArbol.nombreDirecto(e);
        if (tipoCambiar.es(Tipo.Categoria.DESCONOCIDO) && nombre != null && ambito.buscar(nombre.getText()) == null) {
            return;
        }
        Atributos a = visit(e);
        if (a.tipo.es(Tipo.Categoria.ERROR)) {
            return;
        }
        if (a.constante == null) {
            reporte.error(e, "la etiqueta de 'caso' debe ser una constante: un literal o una variable 'final' con valor constante");
            return;
        }
        if (!tipoValido) {
            return;
        }
        Object clave;
        if (tipoCambiar.equals(Tipo.CADENA)) {
            if (!(a.constante instanceof String)) {
                reporte.error(e, "la etiqueta de 'caso' es '" + a.tipo + "' pero el 'cambiar' es sobre 'cadena'");
                return;
            }
            clave = a.constante;
        } else {
            if (!(a.constante instanceof Integer || a.constante instanceof Character)) {
                reporte.error(e, "la etiqueta de 'caso' es '" + a.tipo + "' pero el 'cambiar' es sobre '" + tipoCambiar + "'");
                return;
            }
            int valor = Constantes.comoEntero(a.constante);
            if (tipoCambiar.equals(Tipo.CARACTER) && !Constantes.cabeEnCaracter(valor)) {
                reporte.error(e, "el valor " + valor + " de la etiqueta de 'caso' no cabe en 'caracter'");
                return;
            }
            clave = valor; // 'a' y 97 son el mismo caso para Java
        }
        Integer lineaPrevia = valoresVistos.get(clave);
        if (lineaPrevia != null) {
            reporte.error(e, "etiqueta de 'caso' duplicada: ese valor ya aparece en la linea " + lineaPrevia);
        } else {
            valoresVistos.put(clave, e.getStart().getLine());
        }
    }

    @Override
    public Atributos visitInstruccion_tryCatch(JavaESParser.Instruccion_tryCatchContext ctx) {
        int externasAntes = llamadasExternas;
        visit(ctx.bloque());
        boolean cuerpoLlamaCodigoExterno = llamadasExternas > externasAntes;

        List<Tipo> yaCapturados = new ArrayList<>();
        for (JavaESParser.CapturarSecuenciaContext captura : ctx.capturarSecuencias().capturarSecuencia()) {
            JavaESParser.ParametroContext p = captura.parametro();
            Tipo tipo = tabla.resolverTipo(p.tipo(), reporte);
            revisarTipoDeCaptura(p, tipo, yaCapturados, cuerpoLlamaCodigoExterno);
            yaCapturados.add(tipo);

            Ambito anterior = ambito;
            ambito = new Ambito(Ambito.Clase.BLOQUE, anterior);
            Token id = p.IDENTIFICADOR().getSymbol();
            ReglasDeclaracion.validarNombre(id, "variable", false, reporte);
            SimboloVariable variable = new SimboloVariable(id.getText(), tipo, SimboloVariable.Clase.PARAMETRO,
                id.getLine(), id.getCharPositionInLine() + 1);
            variable.tieneInicializador = true;
            variable.esDeCaptura = true;
            // Dos 'capturar' hermanos pueden usar el mismo nombre (cada uno tiene su
            // ambito), pero no pueden ocultar una local o parametro del metodo.
            declararEnAmbito(variable, id, "la variable de captura");
            decorado.anotarSimbolo(p, variable);
            visit(captura.bloque());
            ambito = anterior;
        }
        if (ctx.finalmenteSecuencia() != null) {
            visit(ctx.finalmenteSecuencia().bloque());
        }
        return null;
    }

    private void revisarTipoDeCaptura(JavaESParser.ParametroContext p, Tipo tipo, List<Tipo> yaCapturados,
                                      boolean cuerpoLlamaCodigoExterno) {
        if (tipo.es(Tipo.Categoria.ERROR)) {
            return;
        }
        if (!tipo.es(Tipo.Categoria.DESCONOCIDO)) {
            // Primitivos, cadena y clases del programa (JavaES no tiene herencia,
            // asi que una clase del usuario nunca puede ser una excepcion).
            reporte.error(p.tipo(), "'" + tipo + "' no es una excepcion: 'capturar' solo admite excepciones de Java (Exception, RuntimeException, ...)");
            return;
        }
        Class<?> clase = tipo.claseJava;
        if (clase == null) {
            return; // clase de una biblioteca que no podemos consultar: se acepta (limitacion documentada)
        }
        if (!BibliotecaJava.esExcepcion(clase)) {
            reporte.error(p.tipo(), "'" + tipo + "' no es una excepcion: 'capturar' solo admite excepciones de Java (Exception, RuntimeException, ...)");
            return;
        }
        for (Tipo previo : yaCapturados) {
            if (previo.claseJava != null && previo.claseJava.isAssignableFrom(clase)) {
                reporte.error(p.tipo(), "captura inalcanzable: '" + tipo + "' ya queda capturada por el 'capturar ("
                    + previo + ")' anterior");
                return;
            }
        }
        // Java rechaza capturar una excepcion verificada que el bloque no puede
        // lanzar. Como JavaES no tiene 'lanzar', solo podria lanzarla una llamada
        // a codigo de Java; si no hay ninguna, es un error seguro. Exception y
        // Throwable son la excepcion a la regla (siempre se pueden capturar).
        if (BibliotecaJava.esVerificada(clase) && clase != Exception.class && clase != Throwable.class
                && !cuerpoLlamaCodigoExterno) {
            reporte.error(p.tipo(), "la excepcion verificada '" + tipo + "' nunca se lanza en el cuerpo del 'intentar': "
                + "Java no permite capturarla (use Exception o una excepcion no verificada)");
        }
    }

    @Override
    public Atributos visitInstruccion_return(JavaESParser.Instruccion_returnContext ctx) {
        Tipo esperado = metodoActual.tipoRetorno;
        JavaESParser.ExpresionContext e = ctx.expresion();
        if (e == null) {
            if (!esperado.es(Tipo.Categoria.VACIO) && !esperado.es(Tipo.Categoria.ERROR)) {
                reporte.error(ctx.RETORNAR().getSymbol(), "'retornar' sin valor: el metodo '" + metodoActual.nombre
                    + "' debe retornar un valor de tipo '" + esperado + "'");
            }
        } else if (esperado.es(Tipo.Categoria.VACIO)) {
            // Se permite que la expresion sea una llamada 'vacio' para dar UN solo
            // error (el de abajo) en "retornar metodoVacio();".
            llamadaComoInstruccion = UtilArbol.postfijoDirecto(e, false);
            visit(e);
            llamadaComoInstruccion = null;
            reporte.error(e, "el metodo '" + metodoActual.nombre + "' es 'vacio' y no puede retornar un valor");
        } else {
            Atributos valor = visit(e);
            comprobarAsignacion(esperado, valor, e, "en el retorno del metodo '" + metodoActual.nombre + "'");
        }
        return null;
    }

    @Override
    public Atributos visitInstruccion_break(JavaESParser.Instruccion_breakContext ctx) {
        if (nivelBucle == 0 && nivelCambiar == 0) {
            reporte.error(ctx.ROMPER().getSymbol(), "'romper' solo puede usarse dentro de un bucle o de un 'cambiar'");
        }
        return null;
    }

    @Override
    public Atributos visitInstruccion_continue(JavaESParser.Instruccion_continueContext ctx) {
        if (nivelBucle == 0) {
            reporte.error(ctx.CONTINUAR().getSymbol(), "'continuar' solo puede usarse dentro de un bucle");
        }
        return null;
    }

    @Override
    public Atributos visitInstruccion_simple(JavaESParser.Instruccion_simpleContext ctx) {
        if (ctx.bloque() != null) {
            visit(ctx.bloque());
        } else {
            instruccionExpresion(ctx.expresion());
        }
        return null;
    }

    /** Una expresion usada como instruccion (tambien en el inicio y la actualizacion del 'para'). */
    private void instruccionExpresion(JavaESParser.ExpresionContext e) {
        llamadaComoInstruccion = UtilArbol.postfijoDirecto(e, false);
        Atributos a = visit(e);
        llamadaComoInstruccion = null;
        if (!a.tipo.es(Tipo.Categoria.ERROR) && !UtilArbol.esInstruccionValida(e)) {
            reporte.error(e, "esta expresion no es una instruccion valida: solo pueden serlo las asignaciones, "
                + "'++'/'--', las llamadas a metodos y 'nuevo'");
        }
    }

    private void comprobarCondicion(JavaESParser.ExpresionContext e, String instruccion) {
        Tipo tipo = visit(e).tipo;
        if (!tipo.esIndeterminado() && !tipo.equals(Tipo.BOOLEANO)) {
            reporte.error(e, "la condicion de '" + instruccion + "' debe ser 'booleano', pero es '" + tipo + "'");
        }
    }

    // Verifica que 'origen' se pueda guardar en algo de tipo 'destino'
    // (inicializacion, asignacion, retorno). El ancla es el primer token de la expresion.
    private void comprobarAsignacion(Tipo destino, Atributos origen, ParserRuleContext ancla, String contexto) {
        if (origen.tipo.esAsignableA(destino)) {
            return;
        }
        // Unica conversion con perdida que Java acepta sin conversion explicita:
        // una CONSTANTE entera cuyo valor cabe en 'caracter' (caracter c = 65;).
        if (destino.equals(Tipo.CARACTER) && origen.constante instanceof Integer
                && Constantes.cabeEnCaracter((Integer) origen.constante)) {
            return;
        }
        reporte.error(ancla, contexto + ": " + incompatibilidad(origen.tipo, destino));
    }

    private String incompatibilidad(Tipo origen, Tipo destino) {
        if (origen.esNumerico() && destino.esNumerico()) {
            return "posible perdida de precision al convertir '" + origen + "' a '" + destino + "'";
        }
        if (origen.es(Tipo.Categoria.NULO)) {
            return "'nulo' no se puede asignar al tipo primitivo '" + destino + "'";
        }
        return "tipos incompatibles, '" + origen + "' no se puede convertir a '" + destino + "'";
    }

    // ======================================================================
    // Expresiones: una regla por nivel de precedencia
    // ======================================================================

    private Atributos anotar(ParserRuleContext ctx, Atributos a) {
        decorado.anotarConstante(ctx, a.constante);
        return a;
    }

    @Override
    public Atributos visitExpresion(JavaESParser.ExpresionContext ctx) {
        return anotar(ctx, visit(ctx.asignacion()));
    }

    @Override
    public Atributos visitAsignacion(JavaESParser.AsignacionContext ctx) {
        if (ctx.operadorAsignacion() == null) {
            return anotar(ctx, visit(ctx.logicoOr()));
        }
        Token operador = ctx.operadorAsignacion().getStart();
        boolean esSimple = operador.getType() == JavaESParser.ASIGNACION;
        JavaESParser.InvocableContext nombreDestino = UtilArbol.nombreDirecto(ctx.logicoOr());

        // En "x = valor" la x no se LEE: no cuenta como uso de la variable.
        destinoDeAsignacion = esSimple ? nombreDestino : null;
        Atributos izquierda = visit(ctx.logicoOr());
        destinoDeAsignacion = null;
        Atributos derecha = visit(ctx.asignacion());

        if (izquierda.tipo.es(Tipo.Categoria.ERROR)) {
            return Atributos.ERROR;
        }
        if (!izquierda.esVariable) {
            reporte.error(ctx.logicoOr(), "el lado izquierdo de '" + operador.getText()
                + "' debe ser una variable: no se puede asignar a esta expresion");
            return Atributos.ERROR;
        }
        if (izquierda.simbolo instanceof SimboloVariable) {
            SimboloVariable destino = (SimboloVariable) izquierda.simbolo;
            // Una local 'final' declarada SIN valor puede recibirlo despues, una
            // sola vez: eso depende del flujo y lo decide AnalizadorFlujo. En
            // cualquier otro caso asignar a un 'final' es un error seguro.
            boolean laDecideElFlujo = esSimple && destino.clase == SimboloVariable.Clase.LOCAL && !destino.tieneInicializador;
            if (destino.esFinal() && !laDecideElFlujo) {
                reporte.error(ctx.logicoOr(), "no se puede asignar " + destino.descripcionConA() + " '" + destino.nombre
                    + "' porque es 'final' (declarada en la linea " + destino.linea + ")");
            }
        }
        if (esSimple) {
            comprobarAsignacion(izquierda.tipo, derecha, ctx.asignacion(), "en la asignacion");
            if (nombreDestino != null && izquierda.simbolo != null && izquierda.simbolo == derecha.simbolo
                    && UtilArbol.nombreDirecto(ctx.asignacion()) != null) {
                reporte.advertencia(ctx.logicoOr(), "la variable '" + izquierda.simbolo.nombre + "' se asigna a si misma");
            }
        } else {
            comprobarAsignacionCompuesta(operador, izquierda.tipo, derecha);
        }
        return anotar(ctx, Atributos.valor(izquierda.tipo));
    }

    // "a op= b" equivale en Java a "a = (tipo de a)(a op b)": el resultado se
    // convierte solo al tipo del destino, por eso "entero x; x += 1.5;" es valido.
    private void comprobarAsignacionCompuesta(Token operador, Tipo destino, Atributos valor) {
        Tipo origen = valor.tipo;
        if (destino.esIndeterminado() || origen.esIndeterminado()) {
            return;
        }
        String op = operador.getText();
        if (op.equals("+=") && destino.equals(Tipo.CADENA)) {
            return; // concatenacion: admite cualquier valor
        }
        if (!destino.esNumerico() || !origen.esNumerico()) {
            reporte.error(operador, "el operador '" + op + "' no se puede aplicar a '" + destino + "' y '" + origen + "'");
            return;
        }
        if ((op.equals("/=") || op.equals("%=")) && esDivisionEnteraEntreCero(destino, valor)) {
            reporte.advertencia(operador, "division entre cero: lanzara un error al ejecutar");
        }
    }

    private boolean esDivisionEnteraEntreCero(Tipo izquierda, Atributos derecha) {
        return Tipo.promover(izquierda, derecha.tipo).equals(Tipo.ENTERO)
            && (derecha.constante instanceof Integer || derecha.constante instanceof Character)
            && Constantes.comoEntero(derecha.constante) == 0;
    }

    /** Regla semantica de un operador binario: recibe el operador y los atributos de sus dos operandos. */
    private interface ReglaBinaria {
        Atributos aplicar(Token operador, Atributos izquierda, Atributos derecha);
    }

    // Todas las reglas binarias de la gramatica tienen la forma
    //     operando (OPERADOR operando)*
    // y son asociativas por la izquierda: se va acumulando de izquierda a derecha.
    private Atributos cadenaBinaria(ParserRuleContext ctx, ReglaBinaria regla) {
        Atributos acumulado = visit(ctx.getChild(0));
        for (int i = 1; i + 1 < ctx.getChildCount(); i += 2) {
            Token operador = UtilArbol.tokenHijo(ctx, i);
            Atributos derecha = visit(ctx.getChild(i + 1));
            acumulado = regla.aplicar(operador, acumulado, derecha);
        }
        return anotar(ctx, acumulado);
    }

    @Override
    public Atributos visitLogicoOr(JavaESParser.LogicoOrContext ctx) {
        return cadenaBinaria(ctx, this::reglaLogica);
    }

    @Override
    public Atributos visitLogicoAnd(JavaESParser.LogicoAndContext ctx) {
        return cadenaBinaria(ctx, this::reglaLogica);
    }

    @Override
    public Atributos visitIgualdad(JavaESParser.IgualdadContext ctx) {
        return cadenaBinaria(ctx, this::reglaIgualdad);
    }

    @Override
    public Atributos visitRelacion(JavaESParser.RelacionContext ctx) {
        return cadenaBinaria(ctx, this::reglaRelacional);
    }

    @Override
    public Atributos visitSuma(JavaESParser.SumaContext ctx) {
        return cadenaBinaria(ctx, this::reglaAritmetica);
    }

    @Override
    public Atributos visitProducto(JavaESParser.ProductoContext ctx) {
        return cadenaBinaria(ctx, this::reglaAritmetica);
    }

    private String operadorInvalido(Token operador, Tipo a, Tipo b) {
        return "el operador '" + operador.getText() + "' no se puede aplicar a '" + a + "' y '" + b + "'";
    }

    /** && y ||: ambos operandos booleanos. */
    private Atributos reglaLogica(Token operador, Atributos a, Atributos b) {
        boolean aBien = a.tipo.esIndeterminado() || a.tipo.equals(Tipo.BOOLEANO);
        boolean bBien = b.tipo.esIndeterminado() || b.tipo.equals(Tipo.BOOLEANO);
        if (!aBien || !bBien) {
            reporte.error(operador, operadorInvalido(operador, a.tipo, b.tipo) + ": ambos operandos deben ser 'booleano'");
            return Atributos.valor(Tipo.BOOLEANO);
        }
        return Atributos.constante(Tipo.BOOLEANO, Constantes.binaria(operador.getText(), a.constante, b.constante));
    }

    /** == y !=: numero con numero, booleano con booleano, o referencias compatibles. */
    private Atributos reglaIgualdad(Token operador, Atributos a, Atributos b) {
        Tipo x = a.tipo;
        Tipo y = b.tipo;
        if (x.esIndeterminado() || y.esIndeterminado()) {
            return Atributos.valor(Tipo.BOOLEANO);
        }
        boolean valido;
        if (x.esNumerico() && y.esNumerico()) {
            valido = true;
        } else if (x.equals(Tipo.BOOLEANO) && y.equals(Tipo.BOOLEANO)) {
            valido = true;
        } else if (!x.esPrimitivo() && !y.esPrimitivo()) {
            // Referencias (cadena, objeto, nulo): mismo tipo, o alguna es nulo.
            valido = x.equals(y) || x.es(Tipo.Categoria.NULO) || y.es(Tipo.Categoria.NULO);
        } else {
            valido = false;
        }
        if (!valido) {
            reporte.error(operador, operadorInvalido(operador, x, y));
            return Atributos.valor(Tipo.BOOLEANO);
        }
        if (x.equals(Tipo.CADENA) && y.equals(Tipo.CADENA)) {
            reporte.advertencia(operador, "comparar cadenas con '" + operador.getText()
                + "' compara referencias, no su contenido: use .equals()");
        }
        return Atributos.constante(Tipo.BOOLEANO, Constantes.binaria(operador.getText(), a.constante, b.constante));
    }

    /** < > <= >=: solo entre numeros. */
    private Atributos reglaRelacional(Token operador, Atributos a, Atributos b) {
        if (a.tipo.esIndeterminado() || b.tipo.esIndeterminado()) {
            return Atributos.valor(Tipo.BOOLEANO);
        }
        if (!a.tipo.esNumerico() || !b.tipo.esNumerico()) {
            reporte.error(operador, operadorInvalido(operador, a.tipo, b.tipo) + ": ambos operandos deben ser numericos");
            return Atributos.valor(Tipo.BOOLEANO);
        }
        return Atributos.constante(Tipo.BOOLEANO, Constantes.binaria(operador.getText(), a.constante, b.constante));
    }

    /** + - * / %: numeros (con promocion); ademas '+' concatena si algun operando es cadena. */
    private Atributos reglaAritmetica(Token operador, Atributos a, Atributos b) {
        String op = operador.getText();
        Tipo x = a.tipo;
        Tipo y = b.tipo;
        if (op.equals("+") && (x.equals(Tipo.CADENA) || y.equals(Tipo.CADENA))) {
            // Concatenacion: el otro operando puede ser de cualquier tipo.
            return Atributos.constante(Tipo.CADENA, Constantes.binaria(op, a.constante, b.constante));
        }
        if (x.es(Tipo.Categoria.ERROR) || y.es(Tipo.Categoria.ERROR)) {
            return Atributos.ERROR;
        }
        if (x.es(Tipo.Categoria.DESCONOCIDO) || y.es(Tipo.Categoria.DESCONOCIDO)) {
            return Atributos.valor(Tipo.DESCONOCIDO);
        }
        if (!x.esNumerico() || !y.esNumerico()) {
            reporte.error(operador, operadorInvalido(operador, x, y));
            return Atributos.ERROR;
        }
        if ((op.equals("/") || op.equals("%")) && esDivisionEnteraEntreCero(x, b)) {
            reporte.advertencia(operador, "division entre cero: lanzara un error al ejecutar");
        }
        return Atributos.constante(Tipo.promover(x, y), Constantes.binaria(op, a.constante, b.constante));
    }

    // unaria: (! + - ++ --)* postfijo. Los prefijos se aplican de adentro hacia
    // afuera: el mas cercano al operando primero.
    @Override
    public Atributos visitUnaria(JavaESParser.UnariaContext ctx) {
        int prefijos = ctx.getChildCount() - 1;
        if (prefijos == 0) {
            return anotar(ctx, visit(ctx.postfijo()));
        }
        Atributos actual;
        int siguiente = prefijos - 1;
        // Caso especial de Java: 2147483648 no cabe en 'entero', pero SI es valido
        // justo despues de un '-' (es el entero minimo). Se revisa junto con su signo.
        String literal = literalEnteroDirecto(ctx.postfijo());
        if (literal != null && UtilArbol.tokenHijo(ctx, siguiente).getType() == JavaESParser.RESTA) {
            actual = literalEntero(ctx.postfijo().getStart(), literal, true);
            siguiente--;
        } else {
            actual = visit(ctx.postfijo());
        }
        for (int i = siguiente; i >= 0; i--) {
            actual = aplicarPrefijo(UtilArbol.tokenHijo(ctx, i), actual);
        }
        return anotar(ctx, actual);
    }

    private String literalEnteroDirecto(JavaESParser.PostfijoContext p) {
        if (!p.sufijo().isEmpty() || p.primaria().literal() == null || p.primaria().literal().ENTERO() == null) {
            return null;
        }
        return p.primaria().literal().ENTERO().getText();
    }

    private Atributos aplicarPrefijo(Token operador, Atributos a) {
        String op = operador.getText();
        switch (operador.getType()) {
            case JavaESParser.NEGACION:
                if (!a.tipo.esIndeterminado() && !a.tipo.equals(Tipo.BOOLEANO)) {
                    reporte.error(operador, "el operador '!' requiere un operando 'booleano', pero es '" + a.tipo + "'");
                    return Atributos.valor(Tipo.BOOLEANO);
                }
                return Atributos.constante(Tipo.BOOLEANO, Constantes.unaria(op, a.constante));
            case JavaESParser.SUMA:
            case JavaESParser.RESTA:
                if (a.tipo.esIndeterminado()) {
                    return Atributos.valor(a.tipo);
                }
                if (!a.tipo.esNumerico()) {
                    reporte.error(operador, "el operador '" + op + "' requiere un operando numerico, pero es '" + a.tipo + "'");
                    return Atributos.ERROR;
                }
                // Promocion unaria de Java: caracter pasa a entero.
                return Atributos.constante(Tipo.promover(a.tipo, a.tipo), Constantes.unaria(op, a.constante));
            default:
                return incrementoODecremento(operador, a);
        }
    }

    /** ++ y -- (prefijo o postfijo): el operando debe ser una variable numerica no 'final'. */
    private Atributos incrementoODecremento(Token operador, Atributos a) {
        String op = operador.getText();
        if (a.tipo.es(Tipo.Categoria.ERROR)) {
            return Atributos.ERROR;
        }
        if (!a.esVariable) {
            reporte.error(operador, "el operador '" + op + "' solo se puede aplicar a una variable");
            return Atributos.ERROR;
        }
        if (a.simbolo instanceof SimboloVariable && a.simbolo.esFinal()) {
            SimboloVariable v = (SimboloVariable) a.simbolo;
            reporte.error(operador, "no se puede modificar " + v.descripcion() + " '" + v.nombre + "' con '" + op
                + "' porque es 'final' (declarada en la linea " + v.linea + ")");
        }
        if (!a.tipo.esIndeterminado() && !a.tipo.esNumerico()) {
            reporte.error(operador, "el operador '" + op + "' requiere una variable numerica, pero es '" + a.tipo + "'");
            return Atributos.ERROR;
        }
        return Atributos.valor(a.tipo); // el resultado es un valor, ya no una variable
    }

    // ======================================================================
    // postfijo: primaria seguida de sufijos  ( .nombre | (argumentos) | ++ | -- )
    // Aqui se resuelven nombres, accesos a miembros y llamadas.
    // ======================================================================

    @Override
    public Atributos visitPostfijo(JavaESParser.PostfijoContext ctx) {
        List<JavaESParser.SufijoContext> sufijos = ctx.sufijo();
        JavaESParser.InvocableContext inv = ctx.primaria().invocable();
        boolean sigueLlamada = !sufijos.isEmpty() && sufijos.get(0).argumentos() != null;

        Atributos actual = Atributos.ERROR; // lo que vale la cadena hasta el sufijo ya procesado
        Tipo claseNombrada = null;          // != null si lo ultimo leido fue un NOMBRE DE CLASE
        boolean esSuper = false;
        int i = 0;

        // ---- Parte inicial ----
        if (inv == null) {
            actual = visit(ctx.primaria()); // parentesis, literal o 'nuevo'
        } else if (inv.IDENTIFICADOR() != null) {
            if (sigueLlamada) {
                actual = llamadaSimple(inv, sufijos.get(0).argumentos());
                i = 1;
            } else {
                String nombre = inv.getText();
                SimboloVariable variable = ambito.buscar(nombre);
                if (variable != null) {
                    actual = usarVariable(inv, variable); // en Java una variable tapa a una clase del mismo nombre
                } else {
                    claseNombrada = nombre.equals("String") ? Tipo.externo("String", String.class) : tabla.tipoPorNombre(nombre);
                    if (claseNombrada == null) {
                        reportarNoDeclarado(inv);
                    }
                }
            }
        } else if (inv.IMPRIMIR() != null) {
            if (sigueLlamada) {
                actual = llamadaImprimir(inv, sufijos.get(0).argumentos());
                i = 1;
            } else {
                reporte.error(inv, "'imprimir' debe usarse como llamada: imprimir(valor)");
            }
        } else if (inv.LEER() != null) {
            if (sigueLlamada) {
                actual = llamadaLeer(inv, sufijos.get(0).argumentos());
                i = 1;
            } else {
                reporte.error(inv, "'leer' debe usarse como llamada: leer()");
            }
        } else if (hayObjetoActual(inv)) {
            // 'este' es el objeto actual. 'super' solo sirve para acceder a un miembro.
            esSuper = inv.SUPER() != null;
            actual = Atributos.valor(Tipo.deClase(claseActual.nombre));
        }

        // ---- Sufijos, de izquierda a derecha ----
        for (; i < sufijos.size(); i++) {
            JavaESParser.SufijoContext s = sufijos.get(i);
            if (s.IDENTIFICADOR() != null) {
                boolean esLlamada = i + 1 < sufijos.size() && sufijos.get(i + 1).argumentos() != null;
                if (esLlamada) {
                    actual = llamadaAMiembro(actual, claseNombrada, esSuper, s, sufijos.get(i + 1).argumentos());
                    i++; // los argumentos ya se consumieron
                } else {
                    actual = accesoAAtributo(actual, claseNombrada, esSuper, s);
                }
                claseNombrada = null;
                esSuper = false;
                continue;
            }
            // Parentesis o ++/-- aplicados a algo que debe ser un valor.
            if (claseNombrada != null || esSuper) {
                reportarUsoComoValor(inv, claseNombrada);
                claseNombrada = null;
                esSuper = false;
                actual = Atributos.ERROR;
            }
            if (s.argumentos() != null) {
                analizarArgumentos(s.argumentos());
                if (!actual.tipo.es(Tipo.Categoria.ERROR)) {
                    reporte.error(s, "solo se puede llamar a un metodo por su nombre: esta expresion no es un metodo");
                }
                actual = Atributos.ERROR;
            } else {
                actual = incrementoODecremento(s.getStart(), actual);
            }
        }

        if (claseNombrada != null || esSuper) {
            reportarUsoComoValor(inv, claseNombrada);
            actual = Atributos.ERROR;
        }
        // 'vacio' no es un valor. Solo se tolera cuando la llamada ES la instruccion.
        if (actual.tipo.es(Tipo.Categoria.VACIO) && ctx != llamadaComoInstruccion) {
            reporte.error(ctx, "esta llamada no produce ningun valor (el metodo es 'vacio'): no puede usarse como valor");
            actual = Atributos.ERROR;
        }
        return anotar(ctx, actual);
    }

    private void reportarUsoComoValor(JavaESParser.InvocableContext inv, Tipo claseNombrada) {
        if (claseNombrada != null) {
            reporte.error(inv, "'" + inv.getText() + "' es el nombre de una clase y no puede usarse como valor");
        } else {
            reporte.error(inv, "'super' solo puede usarse para acceder a un miembro: super.metodo()");
        }
    }

    /** 'este' y 'super' necesitan un objeto actual: no existen en codigo global ni en metodos estaticos. */
    private boolean hayObjetoActual(JavaESParser.InvocableContext inv) {
        String palabra = inv.getText();
        if (claseActual.esEnvoltorio) {
            reporte.error(inv, "'" + palabra + "' solo puede usarse dentro de una clase");
            return false;
        }
        if (contextoEstatico) {
            reporte.error(inv, "'" + palabra + "' no puede usarse en un contexto estatico: no hay un objeto actual");
            return false;
        }
        return true;
    }

    // ---- Nombres simples -------------------------------------------------

    private Atributos usarVariable(JavaESParser.InvocableContext inv, SimboloVariable v) {
        boolean esDestino = inv == destinoDeAsignacion;
        if (v.clase == SimboloVariable.Clase.ATRIBUTO && !v.esEstatico() && contextoEstatico) {
            reporte.error(inv, "el atributo de instancia '" + v.nombre
                + "' no puede usarse en un contexto estatico: hace falta un objeto");
        }
        if (v.clase == SimboloVariable.Clase.GLOBAL && v.esPrivado() && !claseActual.esEnvoltorio) {
            reporte.error(inv, "la variable global '" + v.nombre + "' es 'privado' y no es accesible desde la clase '"
                + claseActual.nombre + "'");
        }
        // Regla de Java (JLS 8.3.3): el inicializador de un atributo no puede LEER
        // por su nombre simple un atributo de la misma clase declarado despues
        // (ni a si mismo): todavia no tiene valor.
        SimboloVariable enCurso = atributoEnInicializacion;
        if (enCurso != null && !esDestino && v.propietaria != null && v.propietaria == enCurso.propietaria
                && v.esEstatico() == enCurso.esEstatico() && v.posicion >= enCurso.posicion) {
            reporte.error(inv, v == enCurso
                ? "'" + v.nombre + "' se usa en su propia inicializacion"
                : "referencia adelantada: '" + v.nombre + "' se usa antes de su declaracion (linea " + v.linea + ")");
        }
        // Para locales solo cuentan las lecturas ("x = 1" no es usar x); para
        // atributos y globales cualquier referencia cuenta.
        boolean esLocal = v.clase == SimboloVariable.Clase.LOCAL || v.clase == SimboloVariable.Clase.PARAMETRO;
        if (!esDestino || !esLocal) {
            v.usos++;
        }
        decorado.anotarSimbolo(inv, v);
        return Atributos.variable(v.tipo, v, esDestino ? null : v.valorConstante);
    }

    private void reportarNoDeclarado(JavaESParser.InvocableContext inv) {
        String nombre = inv.getText();
        if (!metodosVisibles(nombre).isEmpty()) {
            reporte.error(inv, "'" + nombre + "' es un metodo: para llamarlo escriba " + nombre
                + "(...); no puede usarse como variable");
        } else {
            reporte.error(inv, "el identificador '" + nombre + "' no esta declarado" + ReglasDeclaracion.sugerencia(nombre));
        }
    }

    // Metodos que se pueden llamar SIN calificar desde el punto actual. Como en
    // Java, gana el ambito mas cercano: si la clase tiene metodos con ese nombre
    // solo se consideran esos; si no, los heredados de Object; si no, los globales.
    private List<SimboloMetodo> metodosVisibles(String nombre) {
        if (!claseActual.esEnvoltorio) {
            List<SimboloMetodo> propios = claseActual.metodosLlamados(nombre);
            if (!propios.isEmpty()) {
                return propios;
            }
            List<SimboloMetodo> deObject = BibliotecaJava.metodosDeObject(nombre);
            if (!deObject.isEmpty()) {
                return deObject;
            }
        }
        return tabla.envoltorio.metodosLlamados(nombre);
    }

    // ---- Llamadas ----------------------------------------------------------

    private List<Atributos> analizarArgumentos(JavaESParser.ArgumentosContext ctx) {
        List<Atributos> argumentos = new ArrayList<>();
        for (JavaESParser.ExpresionContext e : ctx.expresion()) {
            argumentos.add(visit(e));
        }
        return argumentos;
    }

    /** Llamada sin calificar: metodo(args). */
    private Atributos llamadaSimple(JavaESParser.InvocableContext inv, JavaESParser.ArgumentosContext argsCtx) {
        String nombre = inv.getText();
        List<Atributos> argumentos = analizarArgumentos(argsCtx);
        List<SimboloMetodo> candidatos = metodosVisibles(nombre);
        if (candidatos.isEmpty()) {
            if (ambito.buscar(nombre) != null) {
                reporte.error(inv, "'" + nombre + "' es una variable, no un metodo: no se puede llamar");
            } else if (tabla.tipoPorNombre(nombre) != null) {
                reporte.error(inv, "'" + nombre + "' es una clase, no un metodo: para crear un objeto use 'nuevo "
                    + nombre + "()'");
            } else {
                reporte.error(inv, "el metodo '" + nombre + "' no esta declarado");
            }
            return Atributos.ERROR;
        }
        SimboloMetodo metodo = resolverSobrecarga(candidatos, argumentos, argsCtx, inv.getStart());
        if (metodo == null) {
            return Atributos.ERROR;
        }
        if (!metodo.esEstatico() && contextoEstatico) {
            reporte.error(inv, "el metodo de instancia '" + nombre
                + "' no puede llamarse desde un contexto estatico: hace falta un objeto");
        }
        if (metodo.esPrivado() && metodo.propietaria != claseActual) {
            reporte.error(inv, "el metodo global '" + nombre + "' es 'privado' y no es accesible desde la clase '"
                + claseActual.nombre + "'");
        }
        metodo.usos++;
        decorado.anotarSimbolo(inv, metodo);
        return Atributos.valor(sobrecargaIncierta ? Tipo.DESCONOCIDO : metodo.tipoRetorno);
    }

    // DECISION: imprimir(x) equivale a System.out.println(x). Acepta un valor de
    // cualquier tipo (o ninguno: imprime una linea vacia) y no devuelve nada.
    private Atributos llamadaImprimir(JavaESParser.InvocableContext inv, JavaESParser.ArgumentosContext argsCtx) {
        List<Atributos> argumentos = analizarArgumentos(argsCtx);
        if (argumentos.size() > 1) {
            reporte.error(inv, "'imprimir' acepta como maximo un argumento, pero recibio " + argumentos.size());
        } else if (argumentos.size() == 1 && argumentos.get(0).tipo.es(Tipo.Categoria.NULO)) {
            // System.out.println(null) no compila: Java no sabe que version de println elegir.
            reporte.error(argsCtx.expresion(0), "no se puede imprimir el literal 'nulo' directamente: en Java la llamada es ambigua");
        }
        return Atributos.valor(Tipo.VACIO);
    }

    // DECISION: leer() lee una linea de la entrada estandar y la devuelve como cadena.
    private Atributos llamadaLeer(JavaESParser.InvocableContext inv, JavaESParser.ArgumentosContext argsCtx) {
        List<Atributos> argumentos = analizarArgumentos(argsCtx);
        if (!argumentos.isEmpty()) {
            reporte.error(inv, "'leer' no recibe argumentos, pero recibio " + argumentos.size());
        }
        decorado.usaLeer = true;
        return Atributos.valor(Tipo.CADENA);
    }

    /** Llamada calificada: objeto.metodo(args), Clase.metodo(args) o super.metodo(args). */
    private Atributos llamadaAMiembro(Atributos receptor, Tipo claseNombrada, boolean esSuper,
                                      JavaESParser.SufijoContext s, JavaESParser.ArgumentosContext argsCtx) {
        Token id = s.IDENTIFICADOR().getSymbol();
        String nombre = id.getText();
        List<Atributos> argumentos = analizarArgumentos(argsCtx);
        List<SimboloMetodo> candidatos;
        SimboloClase claseEstatica = null;

        if (esSuper) {
            candidatos = BibliotecaJava.metodosDeObject(nombre);
            if (candidatos.isEmpty()) {
                // JavaES no tiene herencia: la superclase de toda clase es Object.
                reporte.error(id, "'super' se refiere a Object (JavaES no tiene herencia) y Object no tiene un metodo '"
                    + nombre + "'");
                return Atributos.ERROR;
            }
        } else if (claseNombrada != null) {
            claseEstatica = tabla.claseDe(claseNombrada);
            if (claseEstatica == null) {
                return miembroExterno(id, true);
            }
            candidatos = claseEstatica.metodosLlamados(nombre);
            if (candidatos.isEmpty()) {
                reporte.error(id, "la clase '" + claseEstatica.nombre + "' no tiene un metodo '" + nombre + "'");
                return Atributos.ERROR;
            }
        } else {
            Tipo tipo = receptor.tipo;
            switch (tipo.categoria) {
                case ERROR:
                    return Atributos.ERROR;
                case DESCONOCIDO:
                    return miembroExterno(id, true);
                case CADENA:
                    return llamadaSobreCadena(id, argumentos, argsCtx);
                case CLASE:
                    SimboloClase clase = tabla.claseDe(tipo);
                    if (clase == null) {
                        return Atributos.ERROR;
                    }
                    candidatos = clase.metodosLlamados(nombre);
                    if (candidatos.isEmpty()) {
                        candidatos = BibliotecaJava.metodosDeObject(nombre);
                    }
                    if (candidatos.isEmpty()) {
                        reporte.error(id, "la clase '" + clase.nombre + "' no tiene un metodo '" + nombre + "'");
                        return Atributos.ERROR;
                    }
                    break;
                case NULO:
                    reporte.error(id, "no se puede llamar al metodo '" + nombre + "' sobre 'nulo'");
                    return Atributos.ERROR;
                default:
                    reporte.error(id, "el tipo primitivo '" + tipo + "' no tiene metodos: no se puede llamar a '"
                        + nombre + "'");
                    return Atributos.ERROR;
            }
        }
        SimboloMetodo metodo = resolverSobrecarga(candidatos, argumentos, argsCtx, id);
        if (metodo == null) {
            return Atributos.ERROR;
        }
        if (claseEstatica != null && !metodo.esEstatico()) {
            reporte.error(id, "el metodo '" + nombre + "' no es 'estatico': no puede llamarse con el nombre de la clase '"
                + claseEstatica.nombre + "', hace falta un objeto");
        }
        revisarAccesoPrivado(metodo, id, "el metodo");
        metodo.usos++;
        decorado.anotarSimbolo(s, metodo);
        return Atributos.valor(sobrecargaIncierta ? Tipo.DESCONOCIDO : metodo.tipoRetorno);
    }

    private Atributos llamadaSobreCadena(Token id, List<Atributos> argumentos, JavaESParser.ArgumentosContext argsCtx) {
        String nombre = id.getText();
        // Solo las versiones de la tabla con la misma cantidad de argumentos.
        List<SimboloMetodo> conEsaCantidad = new ArrayList<>();
        for (SimboloMetodo m : BibliotecaJava.metodosDeCadena(nombre)) {
            if (m.tiposParametros.size() == argumentos.size()) {
                conEsaCantidad.add(m);
            }
        }
        if (!conEsaCantidad.isEmpty()) {
            SimboloMetodo metodo = resolverSobrecarga(conEsaCantidad, argumentos, argsCtx, id);
            return metodo == null ? Atributos.ERROR : Atributos.valor(metodo.tipoRetorno);
        }
        // No esta en la tabla: antes de dar error se confirma con el JDK que String
        // de verdad no tiene ese metodo. Si lo tiene, se acepta sin verificar tipos.
        if (BibliotecaJava.existeEnString(nombre, argumentos.size())) {
            return Atributos.valor(Tipo.DESCONOCIDO);
        }
        reporte.error(id, "'cadena' no tiene un metodo '" + nombre + "' con " + argumentos.size() + " argumento(s)");
        return Atributos.ERROR;
    }

    // Miembro de una clase de Java que no conocemos: se acepta sin verificar.
    // Solo se comprueba que el nombre no sea una palabra reservada de Java,
    // porque entonces el codigo traducido no compilaria.
    private Atributos miembroExterno(Token id, boolean esLlamada) {
        String nombre = id.getText();
        if (ReglasDeclaracion.esReservadaDeJava(nombre) && !(nombre.equals("class") && !esLlamada)) {
            reporte.error(id, "'" + nombre + "' es una palabra reservada de Java y no puede ser el nombre de un miembro");
            return Atributos.ERROR;
        }
        if (esLlamada) {
            llamadasExternas++;
            return Atributos.valor(Tipo.DESCONOCIDO);
        }
        return Atributos.variable(Tipo.DESCONOCIDO, null, null);
    }

    // Elige la version del metodo que corresponde a los argumentos, como Java:
    //   1. aplicables = misma cantidad y cada argumento asignable a su parametro;
    //   2. si hay varias, gana la MAS ESPECIFICA (sus parametros son asignables
    //      a los de todas las demas);
    //   3. ninguna aplicable o empate -> error.
    // Devuelve null si reporto un error.
    private SimboloMetodo resolverSobrecarga(List<SimboloMetodo> candidatos, List<Atributos> argumentos,
                                             JavaESParser.ArgumentosContext argsCtx, Token id) {
        sobrecargaIncierta = false;
        List<SimboloMetodo> aplicables = new ArrayList<>();
        for (SimboloMetodo m : candidatos) {
            if (m.tiposParametros.size() == argumentos.size() && argumentosAsignables(argumentos, m)) {
                aplicables.add(m);
            }
        }
        if (aplicables.size() == 1) {
            return aplicables.get(0);
        }
        if (aplicables.isEmpty()) {
            if (candidatos.size() == 1) {
                // Una sola version: se puede decir exactamente que esta mal.
                SimboloMetodo unico = candidatos.get(0);
                if (unico.tiposParametros.size() != argumentos.size()) {
                    reporte.error(id, "el metodo '" + unico.firma() + "' espera " + unico.tiposParametros.size()
                        + " argumento(s), pero recibio " + argumentos.size());
                } else {
                    for (int i = 0; i < argumentos.size(); i++) {
                        Tipo parametro = unico.tiposParametros.get(i);
                        if (!argumentos.get(i).tipo.esAsignableA(parametro)) {
                            reporte.error(argsCtx.expresion(i), "en el argumento " + (i + 1) + " de '" + unico.nombre
                                + "': " + incompatibilidad(argumentos.get(i).tipo, parametro));
                        }
                    }
                }
            } else {
                reporte.error(id, "ninguna version del metodo '" + id.getText() + "' acepta los argumentos ("
                    + tiposDe(argumentos) + ")");
            }
            return null;
        }
        for (SimboloMetodo m : aplicables) {
            boolean esLaMasEspecifica = true;
            for (SimboloMetodo otro : aplicables) {
                if (otro != m && !parametrosAsignables(m, otro)) {
                    esLaMasEspecifica = false;
                }
            }
            if (esLaMasEspecifica) {
                return m;
            }
        }
        // Empate. Si algun argumento es de tipo indeterminado no podemos saber cual
        // elegiria Java: no es un error nuestro, solo queda incierto el tipo de retorno.
        for (Atributos a : argumentos) {
            if (a.tipo.esIndeterminado()) {
                sobrecargaIncierta = true;
                return aplicables.get(0);
            }
        }
        reporte.error(id, "la llamada a '" + id.getText() + "' es ambigua: mas de una version acepta los argumentos ("
            + tiposDe(argumentos) + ")");
        return null;
    }

    private boolean argumentosAsignables(List<Atributos> argumentos, SimboloMetodo m) {
        for (int i = 0; i < argumentos.size(); i++) {
            if (!argumentos.get(i).tipo.esAsignableA(m.tiposParametros.get(i))) {
                return false;
            }
        }
        return true;
    }

    private boolean parametrosAsignables(SimboloMetodo desde, SimboloMetodo hacia) {
        for (int i = 0; i < desde.tiposParametros.size(); i++) {
            if (!desde.tiposParametros.get(i).esAsignableA(hacia.tiposParametros.get(i))) {
                return false;
            }
        }
        return true;
    }

    private String tiposDe(List<Atributos> argumentos) {
        StringBuilder sb = new StringBuilder();
        for (Atributos a : argumentos) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(a.tipo);
        }
        return sb.toString();
    }

    // ---- Atributos -----------------------------------------------------------

    /** Acceso calificado a un atributo: objeto.campo, Clase.campo o super.campo. */
    private Atributos accesoAAtributo(Atributos receptor, Tipo claseNombrada, boolean esSuper,
                                      JavaESParser.SufijoContext s) {
        Token id = s.IDENTIFICADOR().getSymbol();
        String nombre = id.getText();
        if (esSuper) {
            reporte.error(id, "'super' se refiere a Object (JavaES no tiene herencia) y Object no tiene un atributo '"
                + nombre + "'");
            return Atributos.ERROR;
        }
        if (claseNombrada != null) {
            SimboloClase clase = tabla.claseDe(claseNombrada);
            if (clase == null) {
                return miembroExterno(id, false);
            }
            SimboloVariable atributo = buscarAtributo(clase, id);
            if (atributo == null) {
                return Atributos.ERROR;
            }
            if (!atributo.esEstatico()) {
                reporte.error(id, "el atributo '" + nombre + "' no es 'estatico': no puede accederse con el nombre de la clase '"
                    + clase.nombre + "', hace falta un objeto");
            }
            return usarAtributo(atributo, s, true);
        }
        Tipo tipo = receptor.tipo;
        switch (tipo.categoria) {
            case ERROR:
                return Atributos.ERROR;
            case DESCONOCIDO:
                return miembroExterno(id, false);
            case CLASE:
                SimboloClase clase = tabla.claseDe(tipo);
                SimboloVariable atributo = clase == null ? null : buscarAtributo(clase, id);
                return atributo == null ? Atributos.ERROR : usarAtributo(atributo, s, false);
            case CADENA:
                reporte.error(id, "'cadena' no tiene un atributo '" + nombre + "'"
                    + (nombre.equals("length") ? ": para la longitud use length()" : ""));
                return Atributos.ERROR;
            case NULO:
                reporte.error(id, "no se puede acceder a '" + nombre + "' sobre 'nulo'");
                return Atributos.ERROR;
            default:
                reporte.error(id, "el tipo primitivo '" + tipo + "' no tiene miembros: no se puede acceder a '" + nombre + "'");
                return Atributos.ERROR;
        }
    }

    private SimboloVariable buscarAtributo(SimboloClase clase, Token id) {
        SimboloVariable atributo = clase.atributos.buscarAqui(id.getText());
        if (atributo == null) {
            boolean esMetodo = !clase.metodosLlamados(id.getText()).isEmpty();
            reporte.error(id, "la clase '" + clase.nombre + "' no tiene un atributo '" + id.getText() + "'"
                + (esMetodo ? ": es un metodo, para llamarlo use parentesis" : ""));
        }
        return atributo;
    }

    private Atributos usarAtributo(SimboloVariable atributo, JavaESParser.SufijoContext s, boolean porNombreDeClase) {
        revisarAccesoPrivado(atributo, s.IDENTIFICADOR().getSymbol(), "el atributo");
        atributo.usos++;
        decorado.anotarSimbolo(s, atributo);
        // Solo Clase.CONSTANTE es una expresion constante para Java (objeto.CONSTANTE no).
        return Atributos.variable(atributo.tipo, atributo, porNombreDeClase ? atributo.valorConstante : null);
    }

    // CRITERIO DE VISIBILIDAD: todas las clases generadas quedan en el mismo
    // paquete, asi que 'publico', 'protegido' y sin modificador son accesibles
    // desde cualquier clase del programa. Solo 'privado' restringe: unicamente
    // se puede usar dentro de la clase que lo declara.
    private void revisarAccesoPrivado(Simbolo miembro, Token id, String queEs) {
        if (miembro.esPrivado() && miembro.propietaria != null && miembro.propietaria != claseActual) {
            reporte.error(id, queEs + " '" + miembro.nombre + "' es 'privado' en la clase '" + miembro.propietaria.nombre
                + "' y no es accesible desde aqui");
        }
    }

    // ======================================================================
    // primaria, literales y 'nuevo'
    // ======================================================================

    @Override
    public Atributos visitPrimaria(JavaESParser.PrimariaContext ctx) {
        if (ctx.expresion() != null) {
            // Los parentesis no cambian nada: "(x)" sigue siendo la variable x.
            return anotar(ctx, visit(ctx.expresion()));
        }
        if (ctx.literal() != null) {
            return anotar(ctx, visit(ctx.literal()));
        }
        return anotar(ctx, visit(ctx.nuevaInstancia()));
    }

    @Override
    public Atributos visitLiteral(JavaESParser.LiteralContext ctx) {
        Token t = ctx.getStart();
        String texto = t.getText();
        if (ctx.ENTERO() != null) {
            return literalEntero(t, texto, false);
        }
        if (ctx.DECIMAL() != null) {
            double valor = Double.parseDouble(texto);
            if (Double.isInfinite(valor)) {
                reporte.error(t, "el literal decimal es demasiado grande para el tipo 'decimal'");
                return Atributos.valor(Tipo.DECIMAL);
            }
            if (valor == 0.0 && texto.matches(".*[1-9].*")) {
                reporte.error(t, "el literal decimal es demasiado pequeno para el tipo 'decimal'");
                return Atributos.valor(Tipo.DECIMAL);
            }
            return Atributos.constante(Tipo.DECIMAL, valor);
        }
        if (ctx.CADENA() != null || ctx.CARACTER() != null) {
            boolean esCadena = ctx.CADENA() != null;
            Tipo tipo = esCadena ? Tipo.CADENA : Tipo.CARACTER;
            String[] error = new String[1];
            String valor = Constantes.valorDeTexto(texto, error);
            if (valor == null) {
                reporte.error(t, (esCadena ? "cadena" : "caracter") + " no valido en Java: " + error[0]);
                return Atributos.valor(tipo);
            }
            if (esCadena) {
                return Atributos.constante(tipo, valor);
            }
            if (valor.length() != 1) {
                reporte.error(t, "este simbolo no cabe en un solo 'caracter' de Java: use una cadena");
                return Atributos.valor(tipo);
            }
            return Atributos.constante(tipo, valor.charAt(0));
        }
        if (ctx.VERDADERO() != null) {
            return Atributos.constante(Tipo.BOOLEANO, Boolean.TRUE);
        }
        if (ctx.FALSO() != null) {
            return Atributos.constante(Tipo.BOOLEANO, Boolean.FALSE);
        }
        return Atributos.valor(Tipo.NULO);
    }

    // Un literal entero debe caber en 32 bits con signo, igual que 'int' en Java.
    // 'negado' indica que va justo despues de un '-': entonces el limite es 2147483648.
    private Atributos literalEntero(Token t, String texto, boolean negado) {
        BigInteger valor = new BigInteger(texto);
        BigInteger limite = BigInteger.valueOf(Integer.MAX_VALUE).add(negado ? BigInteger.ONE : BigInteger.ZERO);
        if (valor.compareTo(limite) > 0) {
            reporte.error(t, "el literal entero " + texto + " esta fuera del rango de 'entero' (-2147483648 a 2147483647)");
            return Atributos.valor(Tipo.ENTERO);
        }
        return Atributos.constante(Tipo.ENTERO, negado ? valor.negate().intValue() : valor.intValue());
    }

    @Override
    public Atributos visitNuevaInstancia(JavaESParser.NuevaInstanciaContext ctx) {
        Token id = ctx.IDENTIFICADOR().getSymbol();
        String nombre = id.getText();
        List<Atributos> argumentos = ctx.argumentos() == null ? new ArrayList<>() : analizarArgumentos(ctx.argumentos());
        Tipo tipo = tabla.tipoPorNombre(nombre);
        if (tipo == null) {
            reporte.error(id, "no se puede crear un objeto de '" + nombre + "': la clase no esta declarada ni importada"
                + ReglasDeclaracion.sugerencia(nombre));
            return Atributos.ERROR;
        }
        if (tipo.es(Tipo.Categoria.CLASE)) {
            // La gramatica no permite declarar constructores: toda clase del programa
            // solo tiene el constructor por defecto, sin parametros.
            if (!argumentos.isEmpty()) {
                reporte.error(id, "la clase '" + nombre + "' no tiene un constructor con parametros (JavaES no permite declararlos): use 'nuevo "
                    + nombre + "()'");
            }
        } else {
            llamadasExternas++; // constructor de una clase de Java: no se puede verificar
        }
        return Atributos.valor(tipo);
    }
}
