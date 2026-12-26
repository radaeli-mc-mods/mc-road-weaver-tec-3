package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/** Static input of the OpenCL density evaluator. */
record OpenCLDensityProgramPayload(
        int[] nodeInts,
        double[] nodeValues,
        int[] stackInts,
        int[] layerInts,
        double[] layerValues,
        double[] noiseValues,
        int[] permutations,
        int[] splineInts,
        double[] splineLocations,
        int[] splineValueNodes,
        double[] splineDerivatives,
        int[] interpolatedNodes
) {
    static final int NODE_STRIDE = 10;
    private static final int LATTICE_USAGE_SHIFT = 8;
    private static final int MAX_LATTICE_GROUPS = 32 - LATTICE_USAGE_SHIFT;

    static OpenCLDensityProgramPayload from(DensityGraphProgram program) {
        int nodeCount = program.nodes().size();
        int[] latticeGroups = latticeGroups(program);
        int[] usageMasks = nodeUsageMasks(program, latticeGroups);
        int[] nodeInts = new int[Math.multiplyExact(nodeCount, NODE_STRIDE)];
        double[] nodeValues = new double[Math.multiplyExact(nodeCount, 4)];
        for (int i = 0; i < nodeCount; i++) {
            DensityGraphNode node = program.nodes().get(i);
            int base = i * NODE_STRIDE;
            nodeInts[base] = node.type().ordinal();
            nodeInts[base + 1] = node.left();
            nodeInts[base + 2] = node.right();
            nodeInts[base + 3] = node.extraA();
            nodeInts[base + 4] = node.type() == DensityGraphNodeType.INTERPOLATED
                    ? latticeGroups[node.extraA()] : node.extraB();
            nodeInts[base + 5] = usageMasks[i];
            nodeInts[base + 6] = node.sliceMask();
            nodeInts[base + 7] = node.sliceX();
            nodeInts[base + 8] = node.sliceY();
            nodeInts[base + 9] = node.sliceZ();
            nodeValues[i * 4] = node.valueA();
            nodeValues[i * 4 + 1] = node.valueB();
            nodeValues[i * 4 + 2] = node.valueC();
            nodeValues[i * 4 + 3] = node.valueD();
        }

        OpenCLNoiseTables noiseTables = program.noiseTables();
        int[] stackInts = new int[Math.multiplyExact(noiseTables.stacks().size(), 2)];
        List<OpenCLNoiseStack.Layer> layers = new ArrayList<>();
        for (int i = 0; i < noiseTables.stacks().size(); i++) {
            OpenCLNoiseStack stack = noiseTables.stacks().get(i);
            stackInts[i * 2] = layers.size();
            stackInts[i * 2 + 1] = stack.layers().size();
            layers.addAll(stack.layers());
        }
        int[] layerInts = new int[layers.size()];
        double[] layerValues = new double[Math.multiplyExact(layers.size(), 2)];
        for (int i = 0; i < layers.size(); i++) {
            layerInts[i] = layers.get(i).noise();
            layerValues[i * 2] = layers.get(i).frequency();
            layerValues[i * 2 + 1] = layers.get(i).amplitude();
        }

        int noiseCount = noiseTables.noises().size();
        double[] noiseValues = new double[Math.multiplyExact(noiseCount, 4)];
        int[] permutations = new int[Math.multiplyExact(noiseCount, 256)];
        for (int i = 0; i < noiseCount; i++) {
            OpenCLGradientNoise noise = noiseTables.noises().get(i);
            noiseValues[i * 4] = noise.offsetX();
            noiseValues[i * 4 + 1] = noise.offsetY();
            noiseValues[i * 4 + 2] = noise.offsetZ();
            noiseValues[i * 4 + 3] = noise.fudgeYScale();
            byte[] permutation = noise.permutation();
            if (permutation.length != 256) {
                throw new IllegalStateException("noise permutation size must be 256");
            }
            for (int p = 0; p < 256; p++) {
                permutations[i * 256 + p] = permutation[p] & 0xFF;
            }
        }

        List<Double> splineLocations = new ArrayList<>();
        List<Integer> splineValueNodes = new ArrayList<>();
        List<Double> splineDerivatives = new ArrayList<>();
        int[] splineInts = new int[Math.multiplyExact(program.splines().size(), 3)];
        for (int i = 0; i < program.splines().size(); i++) {
            OpenCLSpline spline = program.splines().get(i);
            splineInts[i * 3] = spline.coordinateNode();
            splineInts[i * 3 + 1] = splineLocations.size();
            splineInts[i * 3 + 2] = spline.pointCount();
            splineLocations.addAll(spline.locations());
            splineValueNodes.addAll(spline.valueNodes());
            splineDerivatives.addAll(spline.derivatives());
        }

        return new OpenCLDensityProgramPayload(
                nodeInts,
                nodeValues,
                stackInts,
                layerInts,
                layerValues,
                noiseValues,
                permutations,
                splineInts,
                splineLocations.stream().mapToDouble(Double::doubleValue).toArray(),
                splineValueNodes.stream().mapToInt(Integer::intValue).toArray(),
                splineDerivatives.stream().mapToDouble(Double::doubleValue).toArray(),
                program.interpolatedNodes().stream().mapToInt(Integer::intValue).toArray());
    }

    /** Interpolators with the same cell height share a usage bit, so lattice points skip the others. */
    private static int[] latticeGroups(DensityGraphProgram program) {
        int[] groups = new int[program.interpolatedNodes().size()];
        List<Double> heights = new ArrayList<>();
        for (int slot = 0; slot < groups.length; slot++) {
            double height = program.nodes().get(program.interpolatedNodes().get(slot)).valueB();
            int group = heights.indexOf(height);
            if (group < 0) {
                group = heights.size();
                heights.add(height);
            }
            if (group >= MAX_LATTICE_GROUPS) {
                throw new IllegalStateException("too many interpolation cell heights");
            }
            groups[slot] = group;
        }
        return groups;
    }

    /**
     * Which outputs need each node. A root stops at an interpolation, which it reads from the lattice; the inputs of
     * the interpolations carry the lattice bit of their group instead.
     */
    private static int[] nodeUsageMasks(DensityGraphProgram program, int[] latticeGroups) {
        int[] masks = new int[program.nodes().size()];
        for (DensityGraphRoot root : DensityGraphRoot.values()) {
            if (program.hasRoot(root)) {
                markDependencies(program, masks, program.root(root), 1 << root.ordinal());
            }
        }
        for (int slot = 0; slot < latticeGroups.length; slot++) {
            int interpolation = program.interpolatedNodes().get(slot);
            markDependencies(program, masks, program.nodes().get(interpolation).left(),
                    1 << (LATTICE_USAGE_SHIFT + latticeGroups[slot]));
        }
        return masks;
    }

    private static void markDependencies(DensityGraphProgram program, int[] masks, int nodeIndex, int usageMask) {
        if (nodeIndex < 0 || nodeIndex >= masks.length || (masks[nodeIndex] & usageMask) != 0) {
            return;
        }
        masks[nodeIndex] |= usageMask;
        DensityGraphNode node = program.nodes().get(nodeIndex);
        if (node.type() != DensityGraphNodeType.INTERPOLATED) {
            forEachChild(program, node, child -> markDependencies(program, masks, child, usageMask));
        }
    }

    static void forEachChild(DensityGraphProgram program, DensityGraphNode node, IntConsumer consumer) {
        int children = DensityGraphCompiler.childFields(node.type());
        if ((children & 1) != 0) consumer.accept(node.left());
        if ((children & 2) != 0) consumer.accept(node.right());
        if ((children & 4) != 0) consumer.accept(node.extraA());
        if (node.type() == DensityGraphNodeType.SPLINE) {
            OpenCLSpline spline = program.splines().get(node.extraA());
            consumer.accept(spline.coordinateNode());
            spline.valueNodes().forEach(consumer::accept);
        }
    }
}
