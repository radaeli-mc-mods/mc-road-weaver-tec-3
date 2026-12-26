package net.shiroha233.roadweaver.pathfinding.cache.opencl;

/**
 * One node of the compiled density graph. The meaning of the integer and value fields depends on the type.
 * A bit of {@code sliceMask} (1 = x, 2 = y, 4 = z) pins that coordinate to the matching slice value.
 */
public record DensityGraphNode(
        DensityGraphNodeType type,
        int left,
        int right,
        int extraA,
        int extraB,
        double valueA,
        double valueB,
        double valueC,
        double valueD,
        int sliceMask,
        int sliceX,
        int sliceY,
        int sliceZ
) {}
