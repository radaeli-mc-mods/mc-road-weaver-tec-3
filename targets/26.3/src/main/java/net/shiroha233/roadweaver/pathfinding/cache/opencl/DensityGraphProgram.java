package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Result of compiling density samplers into the kernel's node table. */
public record DensityGraphProgram(
        int rootNode,
        Map<DensityGraphRoot, Integer> roots,
        List<Integer> interpolatedNodes,
        List<DensityGraphNode> nodes,
        OpenCLNoiseTables noiseTables,
        List<OpenCLSpline> splines
) {
    public DensityGraphProgram {
        EnumMap<DensityGraphRoot, Integer> copiedRoots = new EnumMap<>(DensityGraphRoot.class);
        if (roots != null) {
            copiedRoots.putAll(roots);
        }
        roots = Map.copyOf(copiedRoots);
        interpolatedNodes = List.copyOf(interpolatedNodes == null ? List.of() : interpolatedNodes);
        nodes = List.copyOf(nodes == null ? List.of() : nodes);
        noiseTables = noiseTables == null ? new OpenCLNoiseTables(List.of(), List.of()) : noiseTables;
        splines = List.copyOf(splines == null ? List.of() : splines);
    }

    public int root(DensityGraphRoot root) {
        Integer node = roots.get(root);
        if (node == null) {
            throw new IllegalArgumentException("Density root not compiled: " + root);
        }
        return node;
    }

    public boolean hasRoot(DensityGraphRoot root) {
        return roots.containsKey(root);
    }

    public boolean isEmpty() {
        return rootNode < 0 || nodes.isEmpty();
    }
}
