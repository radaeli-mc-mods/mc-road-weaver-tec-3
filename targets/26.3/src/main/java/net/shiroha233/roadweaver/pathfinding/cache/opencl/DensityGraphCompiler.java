package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import net.minecraft.util.CubicSpline;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * Compiles the density samplers of a world into the OpenCL node table. The samplers are the objects the CPU runs, so
 * the graph already holds the rewrites of the density function compiler and the seeded noises.
 */
public final class DensityGraphCompiler {
    private static final Logger LOGGER = LoggerFactory.getLogger("roadweaver");
    private static final String VANILLA = "net.minecraft.world.level.levelgen.densityfunction.";
    private static final String TECTONIC = "dev.worldgen.tectonic.worldgen.densityfunction.";
    private static final int AXIS_X = 1;
    private static final int AXIS_Y = 2;
    private static final int AXIS_Z = 4;

    private final Map<DensitySampler, Map<Context, Integer>> seen = new IdentityHashMap<>();
    private final List<DensityGraphNode> nodes = new ArrayList<>();
    /** Equal nodes are shared: separately compiled samplers of one function would otherwise be evaluated twice. */
    private final Map<DensityGraphNode, Integer> interned = new HashMap<>();
    private final Map<OpenCLSpline, Integer> internedSplines = new HashMap<>();
    /** Coordinates each node still depends on. */
    private final List<Integer> axes = new ArrayList<>();
    private final NoiseTableExtractor noiseTables = new NoiseTableExtractor();
    private final List<OpenCLSpline> splines = new ArrayList<>();

    private DensityGraphCompiler() {}

    /** The pinned coordinates of an enclosing slice and the cell size of an enclosing interpolation. */
    private record Context(int sliceMask, int sliceX, int sliceY, int sliceZ, int cellXz, int cellY) {
        static final Context ROOT = new Context(0, 0, 0, 0, 0, 0);

        Context slice(int mask, int x, int y, int z) {
            return new Context(sliceMask | mask, (mask & AXIS_X) != 0 ? x : sliceX,
                    (mask & AXIS_Y) != 0 ? y : sliceY, (mask & AXIS_Z) != 0 ? z : sliceZ, cellXz, cellY);
        }

        Context unsliced() {
            return new Context(0, 0, 0, 0, cellXz, cellY);
        }

        Context cells(int xz, int y) {
            return new Context(sliceMask, sliceX, sliceY, sliceZ, xz, y);
        }
    }

    public static DensityGraphCompileResult compile(RandomState randomState, DensityFunction root) {
        if (root == null) {
            return DensityGraphCompileResult.unsupported("density root is null");
        }
        try {
            return compile(randomState.getSampler(root));
        } catch (RuntimeException failure) {
            return DensityGraphCompileResult.unsupported("density function cannot be compiled: " + failure);
        }
    }

    public static DensityGraphCompileResult compile(DensitySampler root) {
        if (root == null) {
            return DensityGraphCompileResult.unsupported("density root is null");
        }
        EnumMap<DensityGraphRoot, DensitySampler> roots = new EnumMap<>(DensityGraphRoot.class);
        roots.put(DensityGraphRoot.FINAL_DENSITY, root);
        return build(roots, DensityGraphRoot.FINAL_DENSITY);
    }

    /** Program of the coarse kernel: the surface density and, for find_top_surface, its upper bound. */
    static DensityGraphCompileResult compileSurface(PreliminarySurface surface) {
        EnumMap<DensityGraphRoot, DensitySampler> roots = new EnumMap<>(DensityGraphRoot.class);
        roots.put(DensityGraphRoot.PRELIMINARY_DENSITY, surface.density());
        if (surface.upperBound() != null) {
            roots.put(DensityGraphRoot.PRELIMINARY_UPPER, surface.upperBound());
        }
        return build(roots, DensityGraphRoot.PRELIMINARY_DENSITY);
    }

    static DensityGraphCompileResult compile(Map<DensityGraphRoot, DensitySampler> roots) {
        if (roots == null || roots.get(DensityGraphRoot.FINAL_DENSITY) == null) {
            return DensityGraphCompileResult.unsupported("accurate density roots are incomplete");
        }
        return build(roots, DensityGraphRoot.FINAL_DENSITY);
    }

    private static DensityGraphCompileResult build(Map<DensityGraphRoot, DensitySampler> roots,
                                                   DensityGraphRoot main) {
        DensityGraphCompiler compiler = new DensityGraphCompiler();
        try {
            EnumMap<DensityGraphRoot, Integer> compiled = new EnumMap<>(DensityGraphRoot.class);
            for (DensityGraphRoot root : DensityGraphRoot.values()) {
                DensitySampler sampler = roots.get(root);
                if (sampler != null) {
                    compiled.put(root, compiler.compileNode(sampler, Context.ROOT));
                }
            }
            return DensityGraphCompileResult.supported(compiler.prune(compiled, main));
        } catch (UnsupportedDensityGraphException e) {
            return DensityGraphCompileResult.unsupported(e.getMessage());
        } catch (Throwable failure) {
            LOGGER.info("OpenCL density graph compile failed: error={} message={}",
                    failure.getClass().getName(), failure.getMessage(), failure);
            return DensityGraphCompileResult.unsupported("density graph compile failed: "
                    + failure.getClass().getSimpleName()
                    + (failure.getMessage() == null ? "" : ": " + failure.getMessage()));
        }
    }

    /** Drops the nodes no root reaches and numbers the interpolators. Children keep lower indices than parents. */
    private DensityGraphProgram prune(Map<DensityGraphRoot, Integer> roots, DensityGraphRoot main) {
        boolean[] reachable = new boolean[nodes.size()];
        for (var root : roots.entrySet()) {
            boolean[] ofRoot = new boolean[nodes.size()];
            mark(root.getValue(), ofRoot);
            for (int i = 0; i < ofRoot.length; i++) {
                if (ofRoot[i] && root.getKey() != DensityGraphRoot.FINAL_DENSITY
                        && nodes.get(i).type() == DensityGraphNodeType.INTERPOLATED) {
                    throw new UnsupportedDensityGraphException("interpolation outside the final density");
                }
                reachable[i] |= ofRoot[i];
            }
        }
        int[] renumbered = new int[nodes.size()];
        List<DensityGraphNode> kept = new ArrayList<>();
        List<Integer> interpolated = new ArrayList<>();
        List<OpenCLSpline> keptSplines = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            if (!reachable[i]) {
                continue;
            }
            DensityGraphNode node = nodes.get(i);
            int left = node.left();
            int right = node.right();
            int extraA = node.extraA();
            int extraB = node.extraB();
            int children = childFields(node.type());
            if ((children & 1) != 0 && left >= 0) left = renumbered[left];
            if ((children & 2) != 0 && right >= 0) right = renumbered[right];
            if ((children & 4) != 0 && extraA >= 0) extraA = renumbered[extraA];
            if (node.type() == DensityGraphNodeType.INTERPOLATED) {
                extraA = interpolated.size();
                interpolated.add(kept.size());
            } else if (node.type() == DensityGraphNodeType.SPLINE) {
                OpenCLSpline spline = splines.get(extraA);
                List<Integer> values = new ArrayList<>(spline.valueNodes().size());
                for (int value : spline.valueNodes()) {
                    values.add(renumbered[value]);
                }
                extraA = keptSplines.size();
                keptSplines.add(new OpenCLSpline(renumbered[spline.coordinateNode()], spline.locations(), values,
                        spline.derivatives()));
            }
            renumbered[i] = kept.size();
            kept.add(new DensityGraphNode(node.type(), left, right, extraA, extraB, node.valueA(), node.valueB(),
                    node.valueC(), node.valueD(), node.sliceMask(), node.sliceX(), node.sliceY(), node.sliceZ()));
        }
        EnumMap<DensityGraphRoot, Integer> keptRoots = new EnumMap<>(DensityGraphRoot.class);
        roots.forEach((root, node) -> keptRoots.put(root, renumbered[node]));
        return new DensityGraphProgram(keptRoots.get(main), keptRoots, interpolated, kept, noiseTables.toTables(),
                keptSplines);
    }

    /** Which of left (1), right (2) and extraA (4) hold child node indices. */
    static int childFields(DensityGraphNodeType type) {
        return switch (type) {
            case CONSTANT, GRADIENT, NOISE, SPLINE, END_ISLAND, DISTANCE_TO_POINT -> 0;
            case CLAMP, ABS, SQUARE, CUBE, SQRT, LEAKY_RELU, RECIPROCAL, NEGATE, SQUEEZE, LOG, SIGN, INTERPOLATED -> 1;
            case ADD, SUB, MUL, DIV, MIN, MAX, POW, ROUND, TECTONIC_NOISE -> 3;
            case RANGE_CHOICE, SHIFTED_NOISE, LERP -> 7;
        };
    }

    private void forEachChild(DensityGraphNode node, IntConsumer consumer) {
        int children = childFields(node.type());
        if ((children & 1) != 0 && node.left() >= 0) consumer.accept(node.left());
        if ((children & 2) != 0 && node.right() >= 0) consumer.accept(node.right());
        if ((children & 4) != 0 && node.extraA() >= 0) consumer.accept(node.extraA());
        if (node.type() == DensityGraphNodeType.SPLINE) {
            OpenCLSpline spline = splines.get(node.extraA());
            consumer.accept(spline.coordinateNode());
            spline.valueNodes().forEach(consumer::accept);
        }
    }

    private void mark(int index, boolean[] marked) {
        if (!marked[index]) {
            marked[index] = true;
            forEachChild(nodes.get(index), child -> mark(child, marked));
        }
    }

    private int compileNode(DensitySampler sampler, Context context) {
        Map<Context, Integer> known = seen.computeIfAbsent(sampler, ignored -> new HashMap<>());
        Integer cached = known.get(context);
        if (cached != null) {
            return cached;
        }
        int index = compileUncached(sampler, context);
        known.put(context, index);
        return index;
    }

    private int compileUncached(DensitySampler sampler, Context context) {
        String name = sampler.getClass().getName();
        if (name.startsWith(TECTONIC)) {
            return switch (name.substring(TECTONIC.length())) {
                case "ConfigNoise$NormalSampler" -> tectonicNoise(sampler, context, false);
                case "ConfigNoise$SmoothSampler" -> tectonicNoise(sampler, context, true);
                default -> throw unsupported(name);
            };
        }
        if (!name.startsWith(VANILLA)) {
            throw unsupported(name);
        }
        String type = name.substring(VANILLA.length());
        if (type.startsWith("generator.ShiftNoiseFunction$ShiftB$")) {
            return shiftB(sampler, context);
        }
        return switch (type) {
            case "CachingDensitySampler", "ContextBoundSampler" -> compileNode(child(sampler, 1), context);
            case "op.BlendDensityFunction$Sampler" -> compileNode(child(sampler, 0), context);
            case "generator.ConstantFunction$Sampler" -> constant(number(sampler, 0));
            case "op.BinaryFunction$AddSampler" -> binary(DensityGraphNodeType.ADD, sampler, context);
            case "op.BinaryFunction$SubSampler" -> binary(DensityGraphNodeType.SUB, sampler, context);
            case "op.BinaryFunction$MulSampler" -> binary(DensityGraphNodeType.MUL, sampler, context);
            case "op.BinaryFunction$DivSampler" -> binary(DensityGraphNodeType.DIV, sampler, context);
            case "op.BinaryFunction$MinSampler" -> binary(DensityGraphNodeType.MIN, sampler, context);
            case "op.BinaryFunction$MaxSampler" -> binary(DensityGraphNodeType.MAX, sampler, context);
            case "op.BinaryFunction$ConstAddSampler" -> binary(DensityGraphNodeType.ADD, sampler, context);
            case "op.BinaryFunction$ConstMulSampler" -> binary(DensityGraphNodeType.MUL, sampler, context);
            case "op.BinaryFunction$ConstMinSampler" -> binary(DensityGraphNodeType.MIN, sampler, context);
            case "op.BinaryFunction$ConstMaxSampler" -> binary(DensityGraphNodeType.MAX, sampler, context);
            case "op.BinaryFunction$ConstSubSampler" -> binary(DensityGraphNodeType.SUB, sampler, context);
            case "op.BinaryFunction$ConstDivSampler" -> binary(DensityGraphNodeType.DIV, sampler, context);
            case "op.UnaryFunction$AbsSampler" -> unary(DensityGraphNodeType.ABS, sampler, context, 0);
            case "op.UnaryFunction$SquareSampler" -> unary(DensityGraphNodeType.SQUARE, sampler, context, 0);
            case "op.UnaryFunction$CubeSampler" -> unary(DensityGraphNodeType.CUBE, sampler, context, 0);
            case "op.UnaryFunction$SqrtSampler" -> unary(DensityGraphNodeType.SQRT, sampler, context, 0);
            case "op.UnaryFunction$LeakyReLUSampler" ->
                    unary(DensityGraphNodeType.LEAKY_RELU, sampler, context, number(sampler, 1));
            case "op.UnaryFunction$ReciprocalSampler" ->
                    unary(DensityGraphNodeType.RECIPROCAL, sampler, context, 0);
            case "op.UnaryFunction$NegateSampler" -> unary(DensityGraphNodeType.NEGATE, sampler, context, 0);
            case "op.UnaryFunction$SqueezeSampler" -> unary(DensityGraphNodeType.SQUEEZE, sampler, context, 0);
            case "op.UnaryFunction$LogSampler" -> unary(DensityGraphNodeType.LOG, sampler, context, 0);
            case "op.UnaryFunction$SignSampler" -> unary(DensityGraphNodeType.SIGN, sampler, context, 0);
            case "op.ClampFunction$Sampler" -> {
                int input = compileNode(child(sampler, 0), context);
                yield add(DensityGraphNodeType.CLAMP, input, -1, -1, -1,
                        number(sampler, 1), number(sampler, 2), 0, 0, axes.get(input), context);
            }
            case "op.RangeChoiceFunction$Sampler", "op.RangeChoiceFunction$ConstSampler" ->
                    rangeChoice(compileNode(child(sampler, 0), context), branch(sampler, 3, context),
                            branch(sampler, 4, context), number(sampler, 1), number(sampler, 2), context);
            case "op.IntervalSelectFunction$Sampler" -> intervalSelect(sampler, context);
            case "op.IntervalSelectFunction$SingleThresholdSampler" ->
                    rangeChoice(compileNode(child(sampler, 0), context), compileNode(child(sampler, 2), context),
                            compileNode(child(sampler, 3), context), Double.NEGATIVE_INFINITY, number(sampler, 1),
                            context);
            case "op.LerpFunction$Sampler", "op.LerpFunction$ConstFirstSampler", "op.LerpFunction$ConstSecondSampler" -> {
                int alpha = compileNode(child(sampler, 0), context);
                int first = branch(sampler, 1, context);
                int second = branch(sampler, 2, context);
                yield add(DensityGraphNodeType.LERP, alpha, first, second, -1, 0, 0, 0, 0,
                        axes.get(alpha) | axes.get(first) | axes.get(second), context);
            }
            case "op.PowFunction$Sampler", "op.PowFunction$ConstBaseSampler", "op.PowFunction$ConstExponentSampler" -> {
                int base = branch(sampler, 0, context);
                int exponent = branch(sampler, 1, context);
                yield add(DensityGraphNodeType.POW, base, exponent, -1, -1, 0, 0, 0, 0,
                        axes.get(base) | axes.get(exponent), context);
            }
            case "op.RoundFunction$IntegerMultipleSampler", "op.RoundFunction$Sampler" -> {
                int operation = ((Enum<?>) record(sampler, 0)).ordinal();
                int input = compileNode(child(sampler, 1), context);
                int multiple = type.endsWith("IntegerMultipleSampler") ? -1 : compileNode(child(sampler, 2), context);
                yield add(DensityGraphNodeType.ROUND, input, multiple, -1, operation, 0, 0, 0, 0,
                        axes.get(input) | (multiple < 0 ? 0 : axes.get(multiple)), context);
            }
            case "op.InterpolatedFunction$Sampler" -> interpolated(sampler, context);
            case "op.SliceFunction$XSampler" ->
                    slice(child(sampler, 0), AXIS_X, (int) number(sampler, 1), 0, 0, context);
            case "op.SliceFunction$YSampler" ->
                    slice(child(sampler, 0), AXIS_Y, 0, (int) number(sampler, 1), 0, context);
            case "op.SliceFunction$ZSampler" ->
                    slice(child(sampler, 0), AXIS_Z, 0, 0, (int) number(sampler, 1), context);
            case "op.SliceFunction$XzSampler" -> slice(child(sampler, 0), AXIS_X | AXIS_Z,
                    (int) number(sampler, 1), 0, (int) number(sampler, 2), context);
            case "op.SplineFunction$Sampler" -> spline(sampler, context);
            case "generator.NoiseFunction$Sampler" -> noise((Noise) record(sampler, 0), number(sampler, 1),
                    number(sampler, 2), false, context);
            case "generator.NoiseFunction$ShiftedXzSampler" -> shiftedNoise(compileNode(child(sampler, 0), context),
                    -1, compileNode(child(sampler, 1), context), (Noise) record(sampler, 2), number(sampler, 3),
                    number(sampler, 4), context);
            case "generator.NoiseFunction$ShiftedXyzSampler" -> shiftedNoise(compileNode(child(sampler, 0), context),
                    compileNode(child(sampler, 1), context), compileNode(child(sampler, 2), context),
                    (Noise) record(sampler, 3), number(sampler, 4), number(sampler, 5), context);
            case "generator.GradientFunction$ClampedSampler" -> gradient(sampler, context, 0,
                    number(sampler, 4), number(sampler, 5), number(sampler, 2), number(sampler, 3),
                    number(sampler, 1));
            case "generator.GradientFunction$RepeatSampler" -> gradient(sampler, context, 1,
                    number(sampler, 3), number(sampler, 4), number(sampler, 2), 0, number(sampler, 1));
            case "generator.GradientFunction$MirroredRepeatSampler" -> gradient(sampler, context, 2,
                    number(sampler, 3), number(sampler, 4), number(sampler, 2), 0, number(sampler, 1));
            case "generator.EndIslandFunction$Sampler" -> add(DensityGraphNodeType.END_ISLAND, -1, -1,
                    noiseTables.simplexNoiseIndex((SimplexNoise) record(sampler, 0)), -1, 0, 0, 0, 0,
                    AXIS_X | AXIS_Z, context);
            case "generator.DistanceToPointFunction$Sampler" -> add(DensityGraphNodeType.DISTANCE_TO_POINT, -1, -1,
                    -1, ((Enum<?>) record(sampler, 3)).ordinal(), number(sampler, 0), number(sampler, 1),
                    number(sampler, 2), 0, AXIS_X | AXIS_Y | AXIS_Z, context);
            default -> throw unsupported(name);
        };
    }

    private int constant(double value) {
        return add(DensityGraphNodeType.CONSTANT, -1, -1, -1, -1, value, 0, 0, 0, 0, Context.ROOT);
    }

    /** A record component that is either a sampler or a constant number. */
    private int branch(Object owner, int component, Context context) {
        Object value = record(owner, component);
        return value instanceof DensitySampler sampler
                ? compileNode(sampler, context)
                : constant(((Number) value).doubleValue());
    }

    private int binary(DensityGraphNodeType type, DensitySampler sampler, Context context) {
        int left = branch(sampler, 0, context);
        int right = branch(sampler, 1, context);
        return add(type, left, right, -1, -1, 0, 0, 0, 0, axes.get(left) | axes.get(right), context);
    }

    private int unary(DensityGraphNodeType type, DensitySampler sampler, Context context, double value) {
        int input = compileNode(child(sampler, 0), context);
        return add(type, input, -1, -1, -1, value, 0, 0, 0, axes.get(input), context);
    }

    private int rangeChoice(int input, int inRange, int outOfRange, double min, double max, Context context) {
        return add(DensityGraphNodeType.RANGE_CHOICE, input, inRange, outOfRange, -1, min, max, 0, 0,
                axes.get(input) | axes.get(inRange) | axes.get(outOfRange), context);
    }

    /**
     * The kernel has no interval selection, so it becomes a chain of range choices: the first threshold above the
     * input picks its function, otherwise (a NaN input included) the last function applies, as on the CPU.
     */
    private int intervalSelect(DensitySampler sampler, Context context) {
        float[] thresholds = (float[]) record(sampler, 1);
        DensitySampler[] branches = (DensitySampler[]) record(sampler, 2);
        int input = compileNode(child(sampler, 0), context);
        int result = compileNode(branches[thresholds.length], context);
        for (int i = thresholds.length - 1; i >= 0; i--) {
            result = rangeChoice(input, compileNode(branches[i], context), result, Double.NEGATIVE_INFINITY,
                    thresholds[i], context);
        }
        return result;
    }

    private int interpolated(DensitySampler sampler, Context context) {
        DensitySampler input = child(sampler, 0);
        int cellXz = (int) number(sampler, 1);
        int cellY = (int) number(sampler, 2);
        if (context.cellXz() != 0) {
            // Sampled on the corners of the same cells, the inner interpolation returns its input unchanged.
            if (context.cellXz() == cellXz && context.cellY() == cellY) {
                return compileNode(input, context);
            }
            throw new UnsupportedDensityGraphException("nested interpolation with different cell sizes");
        }
        int wrapped = compileNode(input, context.unsliced().cells(cellXz, cellY));
        if ((axes.get(wrapped) & context.sliceMask()) != 0) {
            throw new UnsupportedDensityGraphException("slice of an interpolated function");
        }
        return add(DensityGraphNodeType.INTERPOLATED, wrapped, -1, -1, -1, cellXz, cellY, 0, 0, axes.get(wrapped),
                context.unsliced());
    }

    private int slice(DensitySampler input, int mask, int x, int y, int z, Context context) {
        int unchanged = compileNode(input, context);
        // A function that ignores the pinned coordinates needs no copy of its nodes.
        return (axes.get(unchanged) & mask) == 0 ? unchanged : compileNode(input, context.slice(mask, x, y, z));
    }

    private int noise(Noise noise, double xzScale, double yScale, boolean swapped, Context context) {
        int dependencies = (xzScale != 0 ? AXIS_X | AXIS_Z : 0) | (yScale != 0 ? AXIS_Y : 0);
        return add(DensityGraphNodeType.NOISE, -1, -1, noiseTables.stackIndex(noise), swapped ? 1 : 0, xzScale,
                yScale, 0, 0, dependencies, context);
    }

    private int shiftedNoise(int x, int y, int z, Noise noise, double xzScale, double yScale, Context context) {
        int dependencies = (xzScale != 0 ? AXIS_X | AXIS_Z : 0) | (yScale != 0 ? AXIS_Y : 0)
                | axes.get(x) | (y < 0 ? 0 : axes.get(y)) | axes.get(z);
        return add(DensityGraphNodeType.SHIFTED_NOISE, x, y, z, noiseTables.stackIndex(noise), xzScale, yScale, 0, 0,
                dependencies, context);
    }

    /** shift_b reads its noise at (z, x, 0), which no plain noise sampler expresses. */
    private int shiftB(DensitySampler sampler, Context context) {
        int noise = noise((Noise) captured(sampler, Noise.class), 0.25D, 0.25D, true, context);
        int factor = constant(4.0D);
        return add(DensityGraphNodeType.MUL, noise, factor, -1, -1, 0, 0, 0, 0, axes.get(noise), context);
    }

    private int tectonicNoise(DensitySampler sampler, Context context, boolean smooth) {
        int stack = noiseTables.stackIndex((Noise) record(sampler, 0));
        int shiftX = compileNode(child(sampler, 1), context);
        int shiftZ = compileNode(child(sampler, 2), context);
        return add(DensityGraphNodeType.TECTONIC_NOISE, shiftX, shiftZ, stack, smooth ? 1 : 0, number(sampler, 3),
                number(sampler, 4), number(sampler, 5), 0,
                AXIS_X | AXIS_Z | axes.get(shiftX) | axes.get(shiftZ), context);
    }

    private int gradient(DensitySampler sampler, Context context, int tiling, double fromValue, double factor,
                         double second, double third, double from) {
        int axis = ((Enum<?>) record(sampler, 0)).ordinal();
        // Clamped gradients keep their bounds, repeating ones their coordinate range.
        return add(DensityGraphNodeType.GRADIENT, -1, -1, axis, tiling, fromValue, factor,
                from, tiling == 0 ? 0 : second, 1 << axis, context,
                tiling == 0 ? (int) second : 0, tiling == 0 ? (int) third : 0);
    }

    private int spline(DensitySampler sampler, Context context) {
        Object root = captured(sampler, Object.class);
        Object multipoint = capturedOrNull(root, CubicSpline.Multipoint.class);
        if (multipoint == null) {
            @SuppressWarnings("unchecked")
            var constantSpline = (net.minecraft.util.BoundedFloatFunction<Object>) root;
            return constant(constantSpline.apply(null));
        }
        return splineValue((CubicSpline<?>) multipoint, context);
    }

    private int splineValue(CubicSpline<?> spline, Context context) {
        if (!(spline instanceof CubicSpline.Multipoint<?> multipoint)) {
            return constant(((Number) record(spline, 0)).doubleValue());
        }
        int coordinate = compileNode(child(multipoint.coordinate(), 0), context);
        int dependencies = axes.get(coordinate);
        float[] locations = multipoint.locations();
        float[] derivatives = multipoint.derivatives();
        List<Double> locationList = new ArrayList<>(locations.length);
        List<Integer> valueNodes = new ArrayList<>(locations.length);
        List<Double> derivativeList = new ArrayList<>(locations.length);
        for (int i = 0; i < locations.length; i++) {
            int value = splineValue(multipoint.values().get(i), context);
            dependencies |= axes.get(value);
            locationList.add((double) locations[i]);
            valueNodes.add(value);
            derivativeList.add((double) derivatives[i]);
        }
        OpenCLSpline table = new OpenCLSpline(coordinate, locationList, valueNodes, derivativeList);
        int index = internedSplines.computeIfAbsent(table, ignored -> {
            splines.add(table);
            return splines.size() - 1;
        });
        return add(DensityGraphNodeType.SPLINE, -1, -1, index, -1, 0, 0, 0, 0, dependencies, context);
    }

    private int add(DensityGraphNodeType type, int left, int right, int extraA, int extraB, double a, double b,
                    double c, double d, int dependencies, Context context) {
        return intern(new DensityGraphNode(type, left, right, extraA, extraB, a, b, c, d, context.sliceMask(),
                context.sliceX(), context.sliceY(), context.sliceZ()), dependencies & ~context.sliceMask());
    }

    private int intern(DensityGraphNode node, int dependencies) {
        return interned.computeIfAbsent(node, ignored -> {
            nodes.add(node);
            axes.add(dependencies);
            return nodes.size() - 1;
        });
    }

    /** Gradient form of {@link #add}: the clamp bounds travel in valueD and in the unused left and right fields. */
    private int add(DensityGraphNodeType type, int left, int right, int extraA, int extraB, double a, double b,
                    double c, double d, int dependencies, Context context, int lower, int upper) {
        return intern(new DensityGraphNode(type, lower, upper, extraA, extraB, a, b, c, d, context.sliceMask(),
                context.sliceX(), context.sliceY(), context.sliceZ()), dependencies & ~context.sliceMask());
    }

    private static Object record(Object owner, int component) {
        Object value = DensityGraphReflection.readRecord(owner, component);
        if (value == null) {
            throw new UnsupportedDensityGraphException(owner.getClass().getName() + " has no component " + component);
        }
        return value;
    }

    private static DensitySampler child(Object owner, int component) {
        if (!(record(owner, component) instanceof DensitySampler sampler)) {
            throw new UnsupportedDensityGraphException(owner.getClass().getName() + " has no input " + component);
        }
        return sampler;
    }

    private static double number(Object owner, int component) {
        return ((Number) record(owner, component)).doubleValue();
    }

    /** A variable captured by an anonymous sampler, or a field of the spline sampler. */
    private static Object captured(Object owner, Class<?> type) {
        Object value = capturedOrNull(owner, type);
        if (value == null) {
            throw new UnsupportedDensityGraphException(owner.getClass().getName() + " has no " + type.getSimpleName());
        }
        return value;
    }

    private static Object capturedOrNull(Object owner, Class<?> type) {
        for (Field field : owner.getClass().getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) {
                continue;
            }
            try {
                field.setAccessible(true);
                Object value = field.get(owner);
                if (type.isInstance(value)) {
                    return value;
                }
            } catch (ReflectiveOperationException failure) {
                return null;
            }
        }
        return null;
    }

    private static UnsupportedDensityGraphException unsupported(String name) {
        return new UnsupportedDensityGraphException("unsupported density sampler: " + name);
    }

    private static final class UnsupportedDensityGraphException extends RuntimeException {
        private UnsupportedDensityGraphException(String message) {
            super(message);
        }
    }
}
