import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// ----------------------------------------------------------------------
// AnalizadorFlujo: TERCER RECORRIDO. Estudia por donde puede pasar la
// ejecucion dentro de cada metodo, con las mismas reglas que Java:
//
//   1. Alcanzabilidad (JLS 14.22): codigo que nunca se ejecuta (despues
//      de 'retornar', 'romper', un bucle infinito...) es un error.
//   2. Retorno: un metodo no 'vacio' debe retornar en TODOS los caminos.
//   3. Asignacion definida (JLS cap. 16): una variable local debe tener
//      valor antes de leerse; una local 'final' no puede recibirlo dos
//      veces.
//
// Como funciona: se recorre el metodo llevando un Estado ("que variables
// tienen valor seguro en este punto y si este punto es alcanzable"). En
// cada bifurcacion (si/sino, bucles, cambiar, intentar) el estado se
// copia para cada rama y al juntarse las ramas se UNEN: una variable solo
// queda "asignada" si lo esta por todos los caminos.
//
// No es optimizacion: nada se elimina ni se transforma. Solo se detectan
// errores que Java rechazaria en el codigo traducido.
//
// Usa el arbol ya decorado por AnalizadorSemantico: de ahi toma a que
// variable se refiere cada nombre y que condiciones son constantes
// (mientras(verdadero), mientras(falso)).
// ----------------------------------------------------------------------
public class AnalizadorFlujo {

    // CRITERIO DE CLASE: usar una variable local sin inicializar es una
    // ADVERTENCIA (el traductor le pone el valor por defecto para que el
    // Java compile). Si se prefiere tratarlo como error, cambiar a true.
    public static final boolean ASIGNACION_DEFINIDA_ES_ERROR = false;

    private final ArbolDecorado decorado;
    private final ReporteSemantico reporte;

    // Durante un recorrido "de prueba" (ver bucle y finallyPuedeCompletar)
    // no se reporta nada: solo interesa el estado resultante.
    private boolean silencioso = false;

    private final Deque<Destino> destinos = new ArrayDeque<>();   // bucles y 'cambiar' abiertos
    private final List<Finalmente> finalmentesAbiertos = new ArrayList<>();
    private final Map<ParserRuleContext, Set<SimboloVariable>> posiblesPorBucle = new HashMap<>();
    private final Map<ParserRuleContext, Boolean> finallyCompleta = new HashMap<>();

    public AnalizadorFlujo(ArbolDecorado decorado, ReporteSemantico reporte) {
        this.decorado = decorado;
        this.reporte = reporte;
    }

    // ======================================================================
    // Estructuras de apoyo
    // ======================================================================

    /** Lo que se sabe en un punto del programa. */
    private static final class Estado {
        // Variables locales que tienen valor por TODOS los caminos que llegan aqui.
        Set<SimboloVariable> asignadas = new HashSet<>();
        // Variables que PODRIAN tener valor por algun camino (para locales 'final').
        Set<SimboloVariable> posibles = new HashSet<>();
        // Ningun camino llega aqui con las variables "en juego" (despues de un
        // 'retornar', o la rama falsa de una condicion siempre verdadera). Java
        // considera entonces que toda variable esta asignada: no hay nada que avisar.
        boolean vacuo = false;
        // La instruccion anterior puede terminar normalmente (regla de alcanzabilidad).
        boolean alcanzable = true;

        Estado copia() {
            Estado c = new Estado();
            c.asignadas.addAll(asignadas);
            c.posibles.addAll(posibles);
            c.vacuo = vacuo;
            c.alcanzable = alcanzable;
            return c;
        }

        void reemplazarPor(Estado otro) {
            asignadas = otro.asignadas;
            posibles = otro.posibles;
            vacuo = otro.vacuo;
            alcanzable = otro.alcanzable;
        }

        /** Despues de retornar/romper/continuar: por aqui ya no pasa la ejecucion. */
        void terminar() {
            asignadas.clear();
            posibles.clear();
            vacuo = true;
            alcanzable = false;
        }

        // Union de dos caminos que se juntan: "asignada" exige ambos caminos
        // (interseccion); "posible" basta con uno (union). Un camino vacuo no aporta.
        static Estado unir(Estado a, Estado b) {
            Estado r;
            if (a.vacuo) {
                r = b.copia();
            } else if (b.vacuo) {
                r = a.copia();
            } else {
                r = a.copia();
                r.asignadas.retainAll(b.asignadas);
                r.posibles.addAll(b.posibles);
            }
            r.alcanzable = a.alcanzable || b.alcanzable;
            return r;
        }

        static Estado unirOpcional(Estado a, Estado b) {
            return b == null ? a : unir(a, b);
        }

        /** Estado de un camino imposible (p. ej. "cuando es falsa" una condicion siempre verdadera). */
        static Estado imposible() {
            Estado e = new Estado();
            e.vacuo = true;
            return e;
        }
    }

    /** Resultado de evaluar una condicion: el estado si resulto verdadera y si resulto falsa. */
    private static final class Par {
        final Estado siVerdadero;
        final Estado siFalso;

        Par(Estado siVerdadero, Estado siFalso) {
            this.siVerdadero = siVerdadero;
            this.siFalso = siFalso;
        }
    }

    /** Un bucle o 'cambiar' abierto: ahi "aterrizan" los romper/continuar de su interior. */
    private static final class Destino {
        final boolean esBucle;
        final int finalmentesAlAbrir;
        Estado alRomper = null;
        Estado alContinuar = null;

        Destino(boolean esBucle, int finalmentesAlAbrir) {
            this.esBucle = esBucle;
            this.finalmentesAlAbrir = finalmentesAlAbrir;
        }
    }

    /** Un 'finalmente' pendiente: todo salto que salga de su 'intentar' pasa antes por el. */
    private static final class Finalmente {
        final Set<SimboloVariable> asignadas;
        final boolean puedeCompletar;

        Finalmente(Set<SimboloVariable> asignadas, boolean puedeCompletar) {
            this.asignadas = asignadas;
            this.puedeCompletar = puedeCompletar;
        }
    }

    // ======================================================================
    // Entrada
    // ======================================================================

    public void analizar(JavaESParser.ProgramaContext programa) {
        for (JavaESParser.ElementoGlobalContext e : programa.elementoGlobal()) {
            if (e.metodoDecl() != null) {
                metodo(e.metodoDecl());
            } else if (e.claseDecl() != null) {
                for (JavaESParser.MiembroClaseContext m : e.claseDecl().miembroClase()) {
                    if (m.metodoDecl() != null) {
                        metodo(m.metodoDecl());
                    }
                }
            }
        }
    }

    private void metodo(JavaESParser.MetodoDeclContext ctx) {
        SimboloMetodo simbolo = (SimboloMetodo) decorado.simboloDe(ctx);
        destinos.clear();
        finalmentesAbiertos.clear();
        Estado estado = new Estado();
        bloque(ctx.bloque(), estado);
        // Si se puede llegar al final del cuerpo sin haber retornado, falta un 'retornar'.
        // Se ancla en la llave de cierre: es el punto donde la ejecucion "se cae" del metodo.
        if (estado.alcanzable && simbolo != null && !simbolo.tipoRetorno.es(Tipo.Categoria.VACIO)) {
            reporte.error(ctx.bloque().LLAVE_CERRADA().getSymbol(), "al metodo '" + simbolo.nombre
                + "' (linea " + simbolo.linea + ") le falta 'retornar' un valor en algun camino");
        }
    }

    // ======================================================================
    // Instrucciones
    // ======================================================================

    private void bloque(JavaESParser.BloqueContext ctx, Estado e) {
        secuencia(ctx.instruccion(), e);
    }

    // Instrucciones una tras otra. Si la anterior no puede terminar normalmente,
    // la siguiente es inalcanzable: se reporta UNA vez (la primera) y se sigue
    // analizando el resto sin repetir el error ni generar otros derivados.
    private void secuencia(List<JavaESParser.InstruccionContext> instrucciones, Estado e) {
        boolean yaReportado = false;
        for (JavaESParser.InstruccionContext i : instrucciones) {
            if (!e.alcanzable) {
                if (!yaReportado && !silencioso) {
                    reporte.error(i, "codigo inalcanzable: esta instruccion nunca se ejecuta");
                }
                yaReportado = true;
                e.alcanzable = true;
                e.vacuo = true;
            }
            instruccion(i, e);
        }
        if (yaReportado) {
            e.terminar();
        }
    }

    private void instruccion(JavaESParser.InstruccionContext i, Estado e) {
        if (i.varLocalDecl() != null) {
            declaraciones(i.varLocalDecl().declaracionVariable().variablesDeclaradas(), e);
        } else if (i.instruccion_if() != null) {
            si(i.instruccion_if(), e);
        } else if (i.instruccion_while() != null) {
            bucle(i.instruccion_while(), e);
        } else if (i.instruccion_for() != null) {
            bucle(i.instruccion_for(), e);
        } else if (i.instruccion_doWhile() != null) {
            bucle(i.instruccion_doWhile(), e);
        } else if (i.instruccion_switch() != null) {
            cambiar(i.instruccion_switch(), e);
        } else if (i.instruccion_tryCatch() != null) {
            intentar(i.instruccion_tryCatch(), e);
        } else if (i.instruccion_return() != null) {
            if (i.instruccion_return().expresion() != null) {
                expresion(i.instruccion_return().expresion(), e);
            }
            e.terminar();
        } else if (i.instruccion_break() != null) {
            saltar(destinos.peek(), e, true);
        } else if (i.instruccion_continue() != null) {
            Destino bucle = null;
            for (Destino d : destinos) { // el mas interno primero; 'continuar' ignora los 'cambiar'
                if (d.esBucle) {
                    bucle = d;
                    break;
                }
            }
            saltar(bucle, e, false);
        } else if (i.instruccion_simple() != null) {
            if (i.instruccion_simple().bloque() != null) {
                bloque(i.instruccion_simple().bloque(), e);
            } else {
                expresion(i.instruccion_simple().expresion(), e);
            }
        }
    }

    private void declaraciones(JavaESParser.VariablesDeclaradasContext variables, Estado e) {
        for (JavaESParser.VariableDeclaradaContext v : variables.variableDeclarada()) {
            SimboloVariable variable = decorado.variableDe(v);
            if (variable == null) {
                continue;
            }
            // Cada vez que se pasa por la declaracion la variable "nace" sin valor
            // (importa dentro de bucles: en cada vuelta es una variable nueva).
            e.asignadas.remove(variable);
            e.posibles.remove(variable);
            if (v.expresion() != null) {
                expresion(v.expresion(), e);
                e.asignadas.add(variable);
                e.posibles.add(variable);
            }
        }
    }

    private void si(JavaESParser.Instruccion_ifContext ctx, Estado e) {
        Par p = condicion(ctx.expresion(), e);
        // Para la alcanzabilidad Java NO mira si la condicion del 'si' es constante
        // (permite "si (falso) {...}"): las dos ramas son siempre alcanzables.
        Estado entonces = p.siVerdadero;
        entonces.alcanzable = true;
        bloque(ctx.bloque(0), entonces);
        Estado sino = p.siFalso;
        sino.alcanzable = true;
        if (ctx.bloque().size() > 1) {
            bloque(ctx.bloque(1), sino);
        }
        e.reemplazarPor(Estado.unir(entonces, sino));
    }

    // ---- Bucles ------------------------------------------------------------

    // Para las locales 'final' hace falta saber que variables PODRIAN haberse
    // asignado en una vuelta anterior del bucle. Eso solo se sabe despues de
    // recorrer el cuerpo, asi que la primera vez se hace un recorrido de prueba
    // (en silencio) y su resultado se guarda; luego se hace el recorrido real.
    private void bucle(ParserRuleContext ctx, Estado e) {
        Set<SimboloVariable> posiblesDeVueltasPrevias = posiblesPorBucle.get(ctx);
        if (posiblesDeVueltasPrevias == null) {
            boolean anterior = silencioso;
            silencioso = true;
            Estado prueba = e.copia();
            prueba.posibles.clear();
            Estado vuelta = recorrerBucle(ctx, prueba);
            silencioso = anterior;
            posiblesDeVueltasPrevias = vuelta.vacuo ? new HashSet<>() : vuelta.posibles;
            posiblesPorBucle.put(ctx, posiblesDeVueltasPrevias);
        }
        e.posibles.addAll(posiblesDeVueltasPrevias);
        recorrerBucle(ctx, e);
    }

    /** Deja en 'e' el estado a la salida del bucle y devuelve el estado al volver a la condicion. */
    private Estado recorrerBucle(ParserRuleContext ctx, Estado e) {
        if (ctx instanceof JavaESParser.Instruccion_whileContext) {
            return mientras((JavaESParser.Instruccion_whileContext) ctx, e);
        }
        if (ctx instanceof JavaESParser.Instruccion_forContext) {
            return para((JavaESParser.Instruccion_forContext) ctx, e);
        }
        return hacerMientras((JavaESParser.Instruccion_doWhileContext) ctx, e);
    }

    private Estado mientras(JavaESParser.Instruccion_whileContext ctx, Estado e) {
        Par p = condicion(ctx.expresion(), e);
        Object constante = decorado.constanteDe(ctx.expresion());
        Estado cuerpo = cuerpoDeBucle(ctx.bloque(), p.siVerdadero, constante, "mientras");
        Destino d = destinos.pop();
        // Se sale del bucle si la condicion puede ser falsa o por un 'romper'.
        Estado salida = p.siFalso;
        salida.alcanzable = !Boolean.TRUE.equals(constante);
        e.reemplazarPor(Estado.unirOpcional(salida, d.alRomper));
        return Estado.unirOpcional(cuerpo, d.alContinuar);
    }

    private Estado para(JavaESParser.Instruccion_forContext ctx, Estado e) {
        JavaESParser.ForInicializacionContext inicio = ctx.forInicializacion();
        if (inicio != null) {
            if (inicio.declaracionFor() != null) {
                declaraciones(inicio.declaracionFor().variablesDeclaradas(), e);
            } else {
                for (JavaESParser.ExpresionContext x : inicio.listaExpresiones().expresion()) {
                    expresion(x, e);
                }
            }
        }
        JavaESParser.ExpresionContext condicion = UtilArbol.condicionDelPara(ctx);
        Par p;
        Object constante;
        if (condicion == null) {
            p = new Par(e.copia(), Estado.imposible()); // sin condicion = siempre verdadera
            constante = Boolean.TRUE;
        } else {
            p = condicion(condicion, e);
            constante = decorado.constanteDe(condicion);
        }
        Estado cuerpo = cuerpoDeBucle(ctx.bloque(), p.siVerdadero, constante, "para");
        Destino d = destinos.pop();
        Estado antesDeActualizar = Estado.unirOpcional(cuerpo, d.alContinuar);
        JavaESParser.ExpresionContext actualizacion = UtilArbol.actualizacionDelPara(ctx);
        if (actualizacion != null) {
            expresion(actualizacion, antesDeActualizar);
        }
        Estado salida = p.siFalso;
        salida.alcanzable = !Boolean.TRUE.equals(constante);
        e.reemplazarPor(Estado.unirOpcional(salida, d.alRomper));
        return antesDeActualizar;
    }

    private Estado hacerMientras(JavaESParser.Instruccion_doWhileContext ctx, Estado e) {
        Estado cuerpo = e.copia();
        destinos.push(new Destino(true, finalmentesAbiertos.size()));
        bloque(ctx.bloque(), cuerpo);
        Destino d = destinos.pop();
        Estado antesDeCondicion = Estado.unirOpcional(cuerpo, d.alContinuar);
        Par p = condicion(ctx.expresion(), antesDeCondicion);
        Object constante = decorado.constanteDe(ctx.expresion());
        Estado salida = p.siFalso;
        salida.alcanzable = antesDeCondicion.alcanzable && !Boolean.TRUE.equals(constante);
        if (!salida.alcanzable) {
            salida.vacuo = true;
        }
        e.reemplazarPor(Estado.unirOpcional(salida, d.alRomper));
        return p.siVerdadero;
    }

    // Recorre el cuerpo de un 'mientras' o 'para' y deja abierto su Destino (lo cierra quien llama).
    private Estado cuerpoDeBucle(JavaESParser.BloqueContext cuerpoCtx, Estado alEntrar, Object condicionConstante,
                                 String nombre) {
        // Java rechaza "mientras (falso) {...}": el cuerpo nunca se ejecutaria.
        if (Boolean.FALSE.equals(condicionConstante) && !silencioso) {
            reporte.error(cuerpoCtx, "codigo inalcanzable: el cuerpo del '" + nombre
                + "' nunca se ejecuta porque su condicion siempre es falsa");
        }
        alEntrar.alcanzable = true;
        destinos.push(new Destino(true, finalmentesAbiertos.size()));
        bloque(cuerpoCtx, alEntrar);
        return alEntrar;
    }

    // ---- cambiar -------------------------------------------------------------

    private void cambiar(JavaESParser.Instruccion_switchContext ctx, Estado e) {
        expresion(ctx.expresion(), e);
        destinos.push(new Destino(false, finalmentesAbiertos.size()));

        List<List<JavaESParser.InstruccionContext>> grupos = new ArrayList<>();
        for (JavaESParser.CasoSwitchContext caso : ctx.casoSwitch()) {
            grupos.add(caso.instruccion());
        }
        if (ctx.defectoSwitch() != null) {
            grupos.add(ctx.defectoSwitch().instruccion());
        }
        // A cada grupo se llega saltando desde el 'cambiar' o "cayendo" desde el
        // grupo anterior si este no termino con 'romper'.
        Estado anterior = null;
        for (List<JavaESParser.InstruccionContext> grupo : grupos) {
            Estado g = e.copia();
            if (anterior != null && anterior.alcanzable) {
                g = Estado.unir(g, anterior);
            }
            secuencia(grupo, g);
            anterior = g;
        }
        Destino d = destinos.pop();
        Estado salida;
        if (ctx.defectoSwitch() == null) {
            // Sin 'defecto' puede que ningun caso coincida: se sale directamente.
            salida = e.copia();
            if (anterior != null && anterior.alcanzable) {
                salida = Estado.unir(salida, anterior);
            }
        } else {
            salida = anterior;
        }
        e.reemplazarPor(Estado.unirOpcional(salida, d.alRomper));
    }

    // ---- intentar / capturar / finalmente -------------------------------------

    private void intentar(JavaESParser.Instruccion_tryCatchContext ctx, Estado e) {
        Estado antes = e.copia();
        JavaESParser.BloqueContext bloqueFinal =
            ctx.finalmenteSecuencia() == null ? null : ctx.finalmenteSecuencia().bloque();
        Set<SimboloVariable> asignadasEnIntentar = asignadasEn(ctx.bloque());
        if (bloqueFinal != null) {
            finalmentesAbiertos.add(new Finalmente(asignadasEn(bloqueFinal), finallyPuedeCompletar(bloqueFinal, antes)));
        }

        Estado resultado = antes.copia();
        bloque(ctx.bloque(), resultado);

        // Una excepcion puede saltar desde CUALQUIER punto del 'intentar': al
        // 'capturar' solo llega con seguridad lo asignado antes del 'intentar'.
        Set<SimboloVariable> asignadasEnCapturas = new HashSet<>();
        for (JavaESParser.CapturarSecuenciaContext captura : ctx.capturarSecuencias().capturarSecuencia()) {
            Estado c = antes.copia();
            c.posibles.addAll(asignadasEnIntentar);
            c.alcanzable = true;
            bloque(captura.bloque(), c);
            resultado = Estado.unir(resultado, c);
            asignadasEnCapturas.addAll(asignadasEn(captura.bloque()));
        }

        if (bloqueFinal != null) {
            finalmentesAbiertos.remove(finalmentesAbiertos.size() - 1);
            Estado f = antes.copia();
            f.posibles.addAll(asignadasEnIntentar);
            f.posibles.addAll(asignadasEnCapturas);
            f.alcanzable = true;
            bloque(bloqueFinal, f);
            if (!f.alcanzable) {
                resultado.terminar(); // si 'finalmente' siempre retorna, nada continua despues
            } else if (!resultado.vacuo) {
                // 'finalmente' se ejecuta siempre: lo que asigna queda asignado.
                resultado.asignadas.addAll(f.asignadas);
                resultado.posibles.addAll(f.posibles);
            }
        }
        e.reemplazarPor(resultado);
    }

    // Saber si un 'finalmente' puede terminar normalmente se necesita ANTES de
    // analizar su 'intentar' (un 'romper' dentro del intentar no sale del bucle
    // si el finalmente siempre retorna). Se averigua con un recorrido de prueba.
    private boolean finallyPuedeCompletar(JavaESParser.BloqueContext bloqueFinal, Estado antes) {
        Boolean guardado = finallyCompleta.get(bloqueFinal);
        if (guardado == null) {
            boolean anterior = silencioso;
            silencioso = true;
            Estado prueba = antes.copia();
            prueba.alcanzable = true;
            bloque(bloqueFinal, prueba);
            silencioso = anterior;
            guardado = prueba.alcanzable;
            finallyCompleta.put(bloqueFinal, guardado);
        }
        return guardado;
    }

    // ---- romper / continuar ---------------------------------------------------

    private void saltar(Destino destino, Estado e, boolean esRomper) {
        if (destino == null) {
            // 'romper'/'continuar' fuera de lugar: AnalizadorSemantico ya lo reporto.
            // Se ignora aqui para no agregar un "codigo inalcanzable" derivado.
            return;
        }
        Estado alLlegar = e.copia();
        alLlegar.alcanzable = true;
        boolean llega = true;
        // El salto atraviesa los 'finalmente' abiertos despues del destino.
        // Simplificacion CONSERVADORA (nunca produce avisos falsos): se da por
        // asignado todo lo que ese 'finalmente' asigna en cualquier parte.
        for (int i = destino.finalmentesAlAbrir; i < finalmentesAbiertos.size(); i++) {
            Finalmente f = finalmentesAbiertos.get(i);
            if (!f.puedeCompletar) {
                llega = false; // un 'finalmente' que siempre retorna "se traga" el salto
            }
            alLlegar.asignadas.addAll(f.asignadas);
            alLlegar.posibles.addAll(f.asignadas);
        }
        if (llega && esRomper) {
            destino.alRomper = Estado.unirOpcional(alLlegar, destino.alRomper);
        } else if (llega) {
            destino.alContinuar = Estado.unirOpcional(alLlegar, destino.alContinuar);
        }
        e.terminar();
    }

    // ======================================================================
    // Expresiones
    // ======================================================================

    /** Recorre una expresion en el orden en que se evalua, registrando lecturas y asignaciones de locales. */
    private void expresion(ParseTree nodo, Estado e) {
        if (nodo instanceof JavaESParser.AsignacionContext
                && ((JavaESParser.AsignacionContext) nodo).operadorAsignacion() != null) {
            asignacion((JavaESParser.AsignacionContext) nodo, e);
            return;
        }
        boolean esLogico = nodo instanceof JavaESParser.LogicoOrContext || nodo instanceof JavaESParser.LogicoAndContext;
        if (esLogico && nodo.getChildCount() > 1) {
            // "a && b": b solo se evalua si a fue verdadera. Tras la expresion
            // completa vale lo comun a ambos resultados.
            Par p = condicion(nodo, e);
            boolean alcanzable = e.alcanzable;
            e.reemplazarPor(Estado.unir(p.siVerdadero, p.siFalso));
            e.alcanzable = alcanzable;
            return;
        }
        if (nodo instanceof JavaESParser.InvocableContext) {
            SimboloVariable variable = decorado.variableDe(nodo);
            if (variable != null) {
                leer(variable, ((JavaESParser.InvocableContext) nodo).getStart(), e);
            }
            return;
        }
        for (int i = 0; i < nodo.getChildCount(); i++) {
            if (nodo.getChild(i) instanceof ParserRuleContext) {
                expresion(nodo.getChild(i), e);
            }
        }
    }

    private void asignacion(JavaESParser.AsignacionContext ctx, Estado e) {
        boolean esSimple = ctx.operadorAsignacion().getStart().getType() == JavaESParser.ASIGNACION;
        JavaESParser.InvocableContext nombre = UtilArbol.nombreDirecto(ctx.logicoOr());
        SimboloVariable destino = nombre == null ? null : decorado.variableDe(nombre);
        boolean esLocal = destino != null && destino.clase == SimboloVariable.Clase.LOCAL;

        if (esSimple && esLocal) {
            // "x = valor": primero se evalua el valor; x no se lee.
            expresion(ctx.asignacion(), e);
            if (destino.esFinal() && !destino.tieneInicializador && !destino.esDuplicado
                    && !e.vacuo && e.posibles.contains(destino) && !silencioso) {
                reporte.error(nombre, "la variable 'final' '" + destino.nombre
                    + "' podria recibir valor mas de una vez (declarada en la linea " + destino.linea + ")");
            }
        } else {
            // "x += valor" lee x; "obj.campo = valor" evalua obj.
            expresion(ctx.logicoOr(), e);
            expresion(ctx.asignacion(), e);
        }
        if (esLocal) {
            e.asignadas.add(destino);
            e.posibles.add(destino);
        }
    }

    private void leer(SimboloVariable v, Token ancla, Estado e) {
        if (v.clase != SimboloVariable.Clase.LOCAL || v.esDuplicado || e.vacuo || e.asignadas.contains(v)) {
            return; // parametros, atributos y globales siempre tienen valor
        }
        e.asignadas.add(v); // se avisa una vez; los usos siguientes no repiten el aviso
        if (silencioso) {
            return;
        }
        if (v.tieneInicializador) {
            // Unico caso posible: "entero x = x + 1;". El traductor no puede
            // arreglarlo con un valor por defecto, asi que siempre es error.
            reporte.error(ancla, "la variable '" + v.nombre + "' se usa en su propia inicializacion, antes de tener valor");
        } else if (v.esFinal() || ASIGNACION_DEFINIDA_ES_ERROR) {
            reporte.error(ancla, "la variable '" + v.nombre + "' podria no haber sido inicializada");
        } else {
            reporte.advertencia(ancla, "la variable '" + v.nombre
                + "' podria usarse sin haber sido inicializada (declarada en la linea " + v.linea + ")");
        }
    }

    // Evalua una expresion usada como condicion y devuelve los dos estados
    // posibles. Sigue las reglas de Java para &&, ||, ! y constantes:
    //   a && b : b se evalua solo si a es verdadera
    //   a || b : b se evalua solo si a es falsa
    //   !a     : intercambia verdadero y falso
    //   constante verdadera: el camino "falso" es imposible (y viceversa)
    private Par condicion(ParseTree nodo, Estado e) {
        Object constante = decorado.constanteDe(nodo);
        if (constante instanceof Boolean) {
            // Una expresion constante solo contiene literales y constantes: no lee
            // ni asigna variables sin valor, asi que no hace falta recorrerla.
            Estado s = e.copia();
            return (Boolean) constante ? new Par(s, Estado.imposible()) : new Par(Estado.imposible(), s);
        }
        if (nodo instanceof JavaESParser.LogicoOrContext && nodo.getChildCount() > 1) {
            Par acumulado = condicion(nodo.getChild(0), e);
            for (int i = 2; i < nodo.getChildCount(); i += 2) {
                Par siguiente = condicion(nodo.getChild(i), acumulado.siFalso);
                acumulado = new Par(Estado.unir(acumulado.siVerdadero, siguiente.siVerdadero), siguiente.siFalso);
            }
            return acumulado;
        }
        if (nodo instanceof JavaESParser.LogicoAndContext && nodo.getChildCount() > 1) {
            Par acumulado = condicion(nodo.getChild(0), e);
            for (int i = 2; i < nodo.getChildCount(); i += 2) {
                Par siguiente = condicion(nodo.getChild(i), acumulado.siVerdadero);
                acumulado = new Par(siguiente.siVerdadero, Estado.unir(acumulado.siFalso, siguiente.siFalso));
            }
            return acumulado;
        }
        if (nodo instanceof JavaESParser.UnariaContext && nodo.getChildCount() > 1) {
            return condicionConPrefijos((JavaESParser.UnariaContext) nodo, 0, e);
        }
        if (nodo instanceof JavaESParser.PostfijoContext) {
            JavaESParser.PostfijoContext p = (JavaESParser.PostfijoContext) nodo;
            if (p.sufijo().isEmpty() && p.primaria().expresion() != null) {
                return condicion(p.primaria().expresion(), e); // (condicion) entre parentesis
            }
        } else if (nodo.getChildCount() == 1 && nodo.getChild(0) instanceof ParserRuleContext) {
            return condicion(nodo.getChild(0), e); // nivel de precedencia sin operador: bajar
        }
        Estado s = e.copia();
        expresion(nodo, s);
        return new Par(s, s.copia());
    }

    private Par condicionConPrefijos(JavaESParser.UnariaContext ctx, int desde, Estado e) {
        int prefijos = ctx.getChildCount() - 1;
        if (desde == prefijos) {
            return condicion(ctx.postfijo(), e);
        }
        if (UtilArbol.tokenHijo(ctx, desde).getType() == JavaESParser.NEGACION) {
            Par p = condicionConPrefijos(ctx, desde + 1, e);
            return new Par(p.siFalso, p.siVerdadero);
        }
        Estado s = e.copia();
        expresion(ctx, s);
        return new Par(s, s.copia());
    }

    // ======================================================================
    // Utilidad
    // ======================================================================

    /** Locales que reciben una asignacion en CUALQUIER parte del subarbol (mirada puramente sintactica). */
    private Set<SimboloVariable> asignadasEn(ParseTree nodo) {
        Set<SimboloVariable> resultado = new HashSet<>();
        recolectarAsignadas(nodo, resultado);
        return resultado;
    }

    private void recolectarAsignadas(ParseTree nodo, Set<SimboloVariable> resultado) {
        if (nodo instanceof JavaESParser.AsignacionContext
                && ((JavaESParser.AsignacionContext) nodo).operadorAsignacion() != null) {
            JavaESParser.InvocableContext nombre =
                UtilArbol.nombreDirecto(((JavaESParser.AsignacionContext) nodo).logicoOr());
            SimboloVariable v = nombre == null ? null : decorado.variableDe(nombre);
            if (v != null && v.clase == SimboloVariable.Clase.LOCAL) {
                resultado.add(v);
            }
        }
        for (int i = 0; i < nodo.getChildCount(); i++) {
            recolectarAsignadas(nodo.getChild(i), resultado);
        }
    }
}
