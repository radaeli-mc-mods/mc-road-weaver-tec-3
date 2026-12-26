package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import net.shiroha233.roadweaver.pathfinding.cache.opencl.bridge.OpenCLBridge;

import java.util.ArrayList;
import java.util.List;

/** The buffers of one density program on one OpenCL runtime. */
final class OpenCLDensityProgramBuffers implements AutoCloseable {
    private final List<OpenCLBridge.DeviceBuffer> arguments;
    private final OpenCLBridge.DeviceBuffer interpolatedNodes;

    private OpenCLDensityProgramBuffers(List<OpenCLBridge.DeviceBuffer> arguments,
                                        OpenCLBridge.DeviceBuffer interpolatedNodes) {
        this.arguments = List.copyOf(arguments);
        this.interpolatedNodes = interpolatedNodes;
    }

    static OpenCLDensityProgramBuffers upload(OpenCLRuntime runtime, OpenCLDensityProgramPayload payload) {
        ArrayList<OpenCLBridge.DeviceBuffer> buffers = new ArrayList<>(11);
        OpenCLBridge.DeviceBuffer interpolatedNodes = null;
        try {
            buffers.add(runtime.upload(payload.nodeInts()));
            buffers.add(runtime.upload(payload.nodeValues()));
            buffers.add(runtime.upload(payload.stackInts()));
            buffers.add(runtime.upload(payload.layerInts()));
            buffers.add(runtime.upload(payload.layerValues()));
            buffers.add(runtime.upload(payload.noiseValues()));
            buffers.add(runtime.upload(payload.permutations()));
            buffers.add(runtime.upload(payload.splineInts()));
            buffers.add(runtime.upload(payload.splineLocations()));
            buffers.add(runtime.upload(payload.splineValueNodes()));
            buffers.add(runtime.upload(payload.splineDerivatives()));
            interpolatedNodes = runtime.upload(payload.interpolatedNodes());
            return new OpenCLDensityProgramBuffers(buffers, interpolatedNodes);
        } catch (Throwable failure) {
            buffers.forEach(OpenCLBridge.DeviceBuffer::close);
            if (interpolatedNodes != null) {
                interpolatedNodes.close();
            }
            throw failure;
        }
    }

    /** The graph arguments of the kernels, GRAPH_PARAMS in the kernel source. */
    List<OpenCLBridge.DeviceBuffer> arguments() {
        return arguments;
    }

    OpenCLBridge.DeviceBuffer interpolatedNodes() {
        return interpolatedNodes;
    }

    @Override
    public void close() {
        arguments.forEach(OpenCLBridge.DeviceBuffer::close);
        interpolatedNodes.close();
    }
}
