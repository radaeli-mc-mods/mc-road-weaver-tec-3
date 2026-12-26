/*
 * Coarse and accurate (NoiseChunk) height sampling on an OpenCL device, for Minecraft 26.3.
 *
 * Density math is float, as in the game, and noise coordinates are double. Floats are only added, subtracted and
 * multiplied directly; divisions and square roots go through double so that they are correctly rounded.
 */
#pragma OPENCL EXTENSION cl_khr_fp64 : enable
#pragma OPENCL FP_CONTRACT OFF

#define NODE_CONSTANT 0
#define NODE_ADD 1
#define NODE_SUB 2
#define NODE_MUL 3
#define NODE_DIV 4
#define NODE_MIN 5
#define NODE_MAX 6
#define NODE_CLAMP 7
#define NODE_ABS 8
#define NODE_SQUARE 9
#define NODE_CUBE 10
#define NODE_SQRT 11
#define NODE_LEAKY_RELU 12
#define NODE_RECIPROCAL 13
#define NODE_NEGATE 14
#define NODE_SQUEEZE 15
#define NODE_LOG 16
#define NODE_SIGN 17
#define NODE_GRADIENT 18
#define NODE_RANGE_CHOICE 19
#define NODE_NOISE 20
#define NODE_SHIFTED_NOISE 21
#define NODE_TECTONIC_NOISE 22
#define NODE_SPLINE 23
#define NODE_INTERPOLATED 24
#define NODE_END_ISLAND 25
#define NODE_LERP 26
#define NODE_POW 27
#define NODE_ROUND 28
#define NODE_DISTANCE_TO_POINT 29

#define NODE_STRIDE 10
#define NODE_LEFT 1
#define NODE_RIGHT 2
#define NODE_EXTRA_A 3
#define NODE_EXTRA_B 4
#define NODE_USAGE 5
#define NODE_SLICE_MASK 6
#define NODE_SLICE_X 7
#define NODE_SLICE_Y 8
#define NODE_SLICE_Z 9

#define PARAM_SAMPLE_COUNT 0
#define PARAM_MIN_X 4
#define PARAM_MIN_Z 5
#define PARAM_STEP 6
#define PARAM_SAMPLE_WIDTH 7
#define PARAM_ROOT_NODE 8
#define PARAM_NODE_COUNT 9
#define PARAM_UPPER_NODE 14
#define PARAM_LOWER_BOUND 15
#define PARAM_SURFACE_CELL_HEIGHT 16

#define ACC_CHUNK_COUNT 0
#define ACC_MIN_Y 1
#define ACC_HEIGHT 2
#define ACC_CELL_WIDTH 3
#define ACC_CELL_HEIGHT 4
#define ACC_CELL_COUNT_XZ 5
#define ACC_CELL_COUNT_Y 6
#define ACC_NODE_COUNT 8
#define ACC_INTERPOLATOR_COUNT 9
#define ACC_LATTICE_POINTS 10
#define ACC_AQUIFER_GRID_Y_SIZE 11
#define ACC_AQUIFER_POINTS 12
#define ACC_AQUIFER_MIN_GRID_Y 13
#define ACC_AQUIFERS_ENABLED 14
#define ACC_SEA_LEVEL 15
#define ACC_LAVA_LEVEL 16
#define ACC_LAVA_THRESHOLD 17
#define ACC_WAY_BELOW_MIN_Y 18
#define ACC_DEFAULT_FLUID_KIND 19
#define ACC_DEFAULT_BLOCK_MASK 20
#define ACC_DEFAULT_FLUID_MASK 21
#define ACC_LAVA_MASK 22
#define ACC_ROOT_FINAL_DENSITY 23
#define ACC_ROOT_PRELIMINARY_DENSITY 24
#define ACC_ROOT_BARRIER 25
#define ACC_ROOT_FLOODEDNESS 26
#define ACC_ROOT_SPREAD 27
#define ACC_ROOT_LAVA 28
#define ACC_ROOT_EXCLUSION 29
#define ACC_AQUIFER_UNIQUE_POINTS 31
#define ACC_PRELIMINARY_POINT_COUNT 32
#define ACC_SPARSE_LATTICE 33
#define ACC_ROOT_PRELIMINARY_UPPER 34
#define ACC_SURFACE_LOWER_BOUND 35
#define ACC_SURFACE_CELL_HEIGHT 36
#define ACC_CHUNK_SURFACE_SAMPLES 121
#define ACC_HEIGHT_PARALLEL_LANES 64

#define USAGE_FINAL_DENSITY 1
#define USAGE_PRELIMINARY_DENSITY 2
#define USAGE_BARRIER 4
#define USAGE_FLOODEDNESS 8
#define USAGE_SPREAD 16
#define USAGE_LAVA 32
#define USAGE_EXCLUSION 64
#define USAGE_PRELIMINARY_UPPER 128
#define USAGE_LATTICE_SHIFT 8

#define MATERIAL_WORLD_SURFACE 1
#define MATERIAL_OCEAN_FLOOR 2
#define MATERIAL_MOTION_BLOCKING 4

#define FLUID_AIR 0
#define FLUID_WATER 1
#define FLUID_LAVA 2
#define FLUID_GENERIC 3

/* How noise coordinates are formed: block * scale * frequency is grouped differently by the two CPU paths. */
#define SAMPLE_POINT 0
#define SAMPLE_VOLUME 1

#define GRAPH_PARAMS \
    __global const int* node_ints, \
    __global const double* node_values, \
    __global const int* stack_ints, \
    __global const int* layer_ints, \
    __global const double* layer_values, \
    __global const double* noise_values, \
    __global const int* permutations, \
    __global const int* spline_ints, \
    __global const double* spline_locations, \
    __global const int* spline_value_nodes, \
    __global const double* spline_derivatives

#define GRAPH_ARGS \
    node_ints, node_values, stack_ints, layer_ints, layer_values, noise_values, permutations, spline_ints, \
    spline_locations, spline_value_nodes, spline_derivatives

__constant int AQUIFER_SURFACE_OFFSETS[26] = {
     0,  0,
    -2, -1,
    -1, -1,
     0, -1,
     1, -1,
    -3,  0,
    -2,  0,
    -1,  0,
     1,  0,
    -2,  1,
    -1,  1,
     0,  1,
     1,  1
};

static int floor_int(double value) {
    int i = (int)value;
    return value < (double)i ? i - 1 : i;
}

static int floor_div_int(int value, int divisor) {
    int quotient = value / divisor;
    int remainder = value % divisor;
    return remainder != 0 && ((remainder < 0) != (divisor < 0)) ? quotient - 1 : quotient;
}

static double lerp(double delta, double start, double end) {
    return start + delta * (end - start);
}

static float lerp_float(float delta, float start, float end) {
    return start + delta * (end - start);
}

static float lerp2_float(float dx, float dy, float v00, float v10, float v01, float v11) {
    return lerp_float(dy, lerp_float(dx, v00, v10), lerp_float(dx, v01, v11));
}

static float lerp3_float(float dx, float dy, float dz,
                         float v000, float v100, float v010, float v110,
                         float v001, float v101, float v011, float v111) {
    return lerp_float(dz, lerp2_float(dx, dy, v000, v100, v010, v110), lerp2_float(dx, dy, v001, v101, v011, v111));
}

static float smoothstep_float(float value) {
    return value * value * value * (value * (value * 6.0f - 15.0f) + 10.0f);
}

static double clamp_double(double value, double min_value, double max_value) {
    return value < min_value ? min_value : fmin(value, max_value);
}

static double clamped_lerp(double start, double end, double delta) {
    if (delta < 0.0) {
        return start;
    }
    if (delta > 1.0) {
        return end;
    }
    return lerp(delta, start, end);
}

static double clamped_map(double value, double old_min, double old_max, double new_min, double new_max) {
    return clamped_lerp(new_min, new_max, (value - old_min) / (old_max - old_min));
}

static float divide_float(float numerator, float denominator) {
    return (float)((double)numerator / (double)denominator);
}

/* Math.min and Math.max: NaN wins, and -0.0 is below 0.0. */
static float java_min(float a, float b) {
    if (a != a) {
        return a;
    }
    if (a == 0.0f && b == 0.0f && signbit(b)) {
        return b;
    }
    return a <= b ? a : b;
}

static float java_max(float a, float b) {
    if (a != a) {
        return a;
    }
    if (a == 0.0f && b == 0.0f && signbit(a)) {
        return b;
    }
    return a >= b ? a : b;
}

static float clamp_java(float value, float min_value, float max_value) {
    return value < min_value ? min_value : java_min(value, max_value);
}

static double perlin_wrap(double value) {
    /* The bounds are Math.nextDown(16777216.0) and its negation. */
    if (value >= -16777215.999999998 && value < 16777215.999999998) {
        return value;
    }
    return value - floor(value / 33554432.0 + 0.5) * 33554432.0;
}

static int permutation(__global const int* permutations, int noise_index, int value) {
    return permutations[noise_index * 256 + (value & 255)];
}

static float grad_dot(int gradient, float x, float y, float z) {
    switch (gradient & 15) {
        case 0: return x + y;
        case 1: return -x + y;
        case 2: return x - y;
        case 3: return -x - y;
        case 4: return x + z;
        case 5: return -x + z;
        case 6: return x - z;
        case 7: return -x - z;
        case 8: return y + z;
        case 9: return -y + z;
        case 10: return y - z;
        case 11: return -y - z;
        case 12: return x + y;
        case 13: return -y + z;
        case 14: return -x + y;
        default: return -y - z;
    }
}

/* PerlinNoise.get, and SmearedPerlinNoise.get when the fudge scale is not 0. */
static float perlin_noise(__global const double* noise_values,
                          __global const int* permutations,
                          int noise_index,
                          double input_x,
                          double input_y,
                          double input_z) {
    double x = perlin_wrap(input_x) + noise_values[noise_index * 4];
    double y = perlin_wrap(input_y) + noise_values[noise_index * 4 + 1];
    double z = perlin_wrap(input_z) + noise_values[noise_index * 4 + 2];
    double fudge = noise_values[noise_index * 4 + 3];
    int floor_x = floor_int(x);
    int floor_y = floor_int(y);
    int floor_z = floor_int(z);
    float local_x = (float)(x - (double)floor_x);
    float local_z = (float)(z - (double)floor_z);
    double exact_y = y - (double)floor_y;
    float alpha_y_input = (float)exact_y;
    float local_y = alpha_y_input;
    if (fudge != 0.0) {
        double limit = input_y >= 0.0 && input_y < exact_y ? input_y : exact_y;
        local_y = (float)(exact_y - (double)floor_int(limit / fudge + (double)1.0e-7f) * fudge);
    }

    int i = permutation(permutations, noise_index, floor_x);
    int j = permutation(permutations, noise_index, floor_x + 1);
    int k = permutation(permutations, noise_index, i + floor_y);
    int l = permutation(permutations, noise_index, i + floor_y + 1);
    int i1 = permutation(permutations, noise_index, j + floor_y);
    int j1 = permutation(permutations, noise_index, j + floor_y + 1);

    float d0 = grad_dot(permutation(permutations, noise_index, k + floor_z), local_x, local_y, local_z);
    float d1 = grad_dot(permutation(permutations, noise_index, i1 + floor_z), local_x - 1.0f, local_y, local_z);
    float d2 = grad_dot(permutation(permutations, noise_index, l + floor_z), local_x, local_y - 1.0f, local_z);
    float d3 = grad_dot(permutation(permutations, noise_index, j1 + floor_z), local_x - 1.0f, local_y - 1.0f, local_z);
    float d4 = grad_dot(permutation(permutations, noise_index, k + floor_z + 1), local_x, local_y, local_z - 1.0f);
    float d5 = grad_dot(permutation(permutations, noise_index, i1 + floor_z + 1),
            local_x - 1.0f, local_y, local_z - 1.0f);
    float d6 = grad_dot(permutation(permutations, noise_index, l + floor_z + 1),
            local_x, local_y - 1.0f, local_z - 1.0f);
    float d7 = grad_dot(permutation(permutations, noise_index, j1 + floor_z + 1),
            local_x - 1.0f, local_y - 1.0f, local_z - 1.0f);

    return lerp3_float(smoothstep_float(local_x), smoothstep_float(alpha_y_input), smoothstep_float(local_z),
            d0, d1, d2, d3, d4, d5, d6, d7);
}

/* NoiseStack.get (SAMPLE_POINT) or NoiseStack.addToVolume (SAMPLE_VOLUME). */
static float noise_stack(__global const int* stack_ints,
                         __global const int* layer_ints,
                         __global const double* layer_values,
                         __global const double* noise_values,
                         __global const int* permutations,
                         int stack,
                         double x,
                         double y,
                         double z,
                         double xz_scale,
                         double y_scale,
                         int mode) {
    int offset = stack_ints[stack * 2];
    int count = stack_ints[stack * 2 + 1];
    float value = 0.0f;
    for (int layer = offset; layer < offset + count; layer++) {
        double frequency = layer_values[layer * 2];
        float amplitude = (float)layer_values[layer * 2 + 1];
        double sample_x;
        double sample_y;
        double sample_z;
        if (mode == SAMPLE_VOLUME) {
            sample_x = x * (xz_scale * frequency);
            sample_y = y * (y_scale * frequency);
            sample_z = z * (xz_scale * frequency);
        } else {
            sample_x = x * xz_scale * frequency;
            sample_y = y * y_scale * frequency;
            sample_z = z * xz_scale * frequency;
        }
        value += amplitude * perlin_noise(noise_values, permutations, layer_ints[layer], sample_x, sample_y, sample_z);
    }
    return value;
}

static double simplex_corner_2d(int gradient, double x, double y) {
    double attenuation = 0.5 - x * x - y * y;
    if (attenuation < 0.0) {
        return 0.0;
    }
    attenuation *= attenuation;
    double dot_value;
    switch (gradient & 15) {
        case 0: dot_value = x + y; break;
        case 1: dot_value = -x + y; break;
        case 2: dot_value = x - y; break;
        case 3: dot_value = -x - y; break;
        case 4: dot_value = x; break;
        case 5: dot_value = -x; break;
        case 6: dot_value = x; break;
        case 7: dot_value = -x; break;
        case 8: dot_value = y; break;
        case 9: dot_value = -y; break;
        case 10: dot_value = y; break;
        default: dot_value = -y; break;
    }
    return attenuation * attenuation * dot_value;
}

static float simplex_noise_2d(__global const double* noise_values,
                              __global const int* permutations,
                              int noise_index,
                              double input_x,
                              double input_y) {
    const double f2 = 0.3660254037844386;
    const double g2 = 0.21132486540518713;
    double x = input_x + noise_values[noise_index * 4];
    double y = input_y + noise_values[noise_index * 4 + 1];
    double skew = (x + y) * f2;
    int cell_x = floor_int(x + skew);
    int cell_y = floor_int(y + skew);
    double unskew = (double)(cell_x + cell_y) * g2;
    double local_x = x - ((double)cell_x - unskew);
    double local_y = y - ((double)cell_y - unskew);
    int offset_x = local_x > local_y ? 1 : 0;
    int offset_y = local_x > local_y ? 0 : 1;
    double middle_x = local_x - (double)offset_x + g2;
    double middle_y = local_y - (double)offset_y + g2;
    double last_x = local_x - 1.0 + 2.0 * g2;
    double last_y = local_y - 1.0 + 2.0 * g2;
    int index_x = cell_x & 255;
    int index_y = cell_y & 255;
    int first = permutation(permutations, noise_index,
            index_x + permutation(permutations, noise_index, index_y)) % 12;
    int middle = permutation(permutations, noise_index,
            index_x + offset_x + permutation(permutations, noise_index, index_y + offset_y)) % 12;
    int last = permutation(permutations, noise_index,
            index_x + 1 + permutation(permutations, noise_index, index_y + 1)) % 12;
    return (float)(70.0 * (
            simplex_corner_2d(first, local_x, local_y)
            + simplex_corner_2d(middle, middle_x, middle_y)
            + simplex_corner_2d(last, last_x, last_y)));
}

/* EndIslandFunction. */
static float end_island_density(__global const double* noise_values,
                                __global const int* permutations,
                                int noise_index,
                                int block_x,
                                int block_z) {
    int section_x = block_x / 8;
    int section_z = block_z / 8;
    int chunk_x = section_x / 2;
    int chunk_z = section_z / 2;
    int sub_x = section_x % 2;
    int sub_z = section_z % 2;
    float height = -100.0f;

    for (int offset_x = -12; offset_x <= 12; offset_x++) {
        for (int offset_z = -12; offset_z <= 12; offset_z++) {
            long total_x = (long)(chunk_x + offset_x);
            long total_z = (long)(chunk_z + offset_z);
            if (total_x * total_x + total_z * total_z > 4096L
                    && simplex_noise_2d(noise_values, permutations, noise_index,
                            (double)total_x, (double)total_z) < -0.9f) {
                float size = fmod(fabs((float)total_x) * 3439.0f + fabs((float)total_z) * 147.0f, 13.0f) + 9.0f;
                float distance_x = (float)(sub_x - offset_x * 2);
                float distance_z = (float)(sub_z - offset_z * 2);
                float squared = distance_x * distance_x + distance_z * distance_z;
                float candidate = 100.0f - (float)sqrt((double)squared) * size;
                candidate = clamp_java(candidate, -100.0f, 80.0f);
                height = java_max(height, candidate);
            }
        }
    }
    return (height - 8.0f) / 128.0f;
}

static float read_value(__global const float* scratch, int base, int node) {
    return node < 0 ? 0.0f : scratch[base + node];
}

/* CubicSpline.Multipoint.sample. */
static float spline_value(__global const int* spline_ints,
                          __global const double* spline_locations,
                          __global const int* spline_value_nodes,
                          __global const double* spline_derivatives,
                          __global const float* scratch,
                          int scratch_base,
                          int spline_index) {
    int int_base = spline_index * 3;
    int point_offset = spline_ints[int_base + 1];
    int last = spline_ints[int_base + 2] - 1;
    float coordinate = read_value(scratch, scratch_base, spline_ints[int_base]);

    int start = last;
    for (int i = 0; i <= last; i++) {
        if (coordinate < (float)spline_locations[point_offset + i]) {
            start = i - 1;
            break;
        }
    }

    if (start < 0 || start == last) {
        int point = point_offset + (start < 0 ? 0 : last);
        float derivative = (float)spline_derivatives[point];
        float value = read_value(scratch, scratch_base, spline_value_nodes[point]);
        float location = (float)spline_locations[point];
        return derivative == 0.0f ? value : value + derivative * (coordinate - location);
    }

    float location0 = (float)spline_locations[point_offset + start];
    float location1 = (float)spline_locations[point_offset + start + 1];
    float delta = divide_float(coordinate - location0, location1 - location0);
    float value0 = read_value(scratch, scratch_base, spline_value_nodes[point_offset + start]);
    float value1 = read_value(scratch, scratch_base, spline_value_nodes[point_offset + start + 1]);
    float derivative0 = (float)spline_derivatives[point_offset + start];
    float derivative1 = (float)spline_derivatives[point_offset + start + 1];
    float a = derivative0 * (location1 - location0) - (value1 - value0);
    float b = -derivative1 * (location1 - location0) + (value1 - value0);
    return lerp_float(delta, value0, value1) + delta * (1.0f - delta) * lerp_float(delta, a, b);
}

static float gradient_value(__global const int* node_ints,
                            __global const double* node_values,
                            int node,
                            int x,
                            int y,
                            int z) {
    int int_base = node * NODE_STRIDE;
    int axis = node_ints[int_base + NODE_EXTRA_A];
    int tiling = node_ints[int_base + NODE_EXTRA_B];
    int coordinate = axis == 0 ? x : (axis == 1 ? y : z);
    float from_value = (float)node_values[node * 4];
    float factor = (float)node_values[node * 4 + 1];
    int from = (int)node_values[node * 4 + 2];
    if (tiling == 0) {
        int clamped = min(max(coordinate, node_ints[int_base + NODE_LEFT]), node_ints[int_base + NODE_RIGHT]);
        return from_value + (float)(clamped - from) * factor;
    }
    int range = (int)node_values[node * 4 + 3];
    int relative = coordinate - from;
    int tile = floor_div_int(relative, range);
    int offset = relative - tile * range;
    if (tiling == 2 && (tile & 1) != 0) {
        offset = range - offset;
    }
    return from_value + (float)offset * factor;
}

static float round_value(float value, int operation) {
    if (operation == 0) {
        return floor(value);
    }
    if (operation == 1) {
        float lower = floor(value);
        return value - lower >= 0.5f ? lower + 1.0f : lower;
    }
    if (operation == 2) {
        return ceil(value);
    }
    return value > 0.0f ? floor(value) : ceil(value);
}

static float distance_value(int metric, float x, float y, float z) {
    if (metric == 0) {
        float squared = x * x + y * y + z * z;
        return (float)sqrt((double)squared);
    }
    if (metric == 1) {
        return x * x + y * y + z * z;
    }
    if (metric == 2) {
        return fabs(x) + fabs(y) + fabs(z);
    }
    return java_max(java_max(fabs(x), fabs(y)), fabs(z));
}

static float evaluate_node(GRAPH_PARAMS,
                           __global const float* scratch,
                           int scratch_base,
                           int node,
                           int x,
                           int y,
                           int z,
                           int mode) {
    int int_base = node * NODE_STRIDE;
    int type = node_ints[int_base];
    int left = node_ints[int_base + NODE_LEFT];
    int right = node_ints[int_base + NODE_RIGHT];
    int extra_a = node_ints[int_base + NODE_EXTRA_A];
    int extra_b = node_ints[int_base + NODE_EXTRA_B];
    int slice_mask = node_ints[int_base + NODE_SLICE_MASK];
    if ((slice_mask & 1) != 0) {
        x = node_ints[int_base + NODE_SLICE_X];
    }
    if ((slice_mask & 2) != 0) {
        y = node_ints[int_base + NODE_SLICE_Y];
    }
    if ((slice_mask & 4) != 0) {
        z = node_ints[int_base + NODE_SLICE_Z];
    }
    double value_a = node_values[node * 4];
    double value_b = node_values[node * 4 + 1];
    double value_c = node_values[node * 4 + 2];

    switch (type) {
        case NODE_CONSTANT:
            return (float)value_a;
        case NODE_ADD:
            return read_value(scratch, scratch_base, left) + read_value(scratch, scratch_base, right);
        case NODE_SUB:
            return read_value(scratch, scratch_base, left) - read_value(scratch, scratch_base, right);
        case NODE_MUL:
            return read_value(scratch, scratch_base, left) * read_value(scratch, scratch_base, right);
        case NODE_DIV:
            return divide_float(read_value(scratch, scratch_base, left), read_value(scratch, scratch_base, right));
        case NODE_MIN:
            return java_min(read_value(scratch, scratch_base, left), read_value(scratch, scratch_base, right));
        case NODE_MAX:
            return java_max(read_value(scratch, scratch_base, left), read_value(scratch, scratch_base, right));
        case NODE_CLAMP:
            return clamp_java(read_value(scratch, scratch_base, left), (float)value_a, (float)value_b);
        case NODE_ABS:
            return fabs(read_value(scratch, scratch_base, left));
        case NODE_SQUARE: {
            float input = read_value(scratch, scratch_base, left);
            return input * input;
        }
        case NODE_CUBE: {
            float input = read_value(scratch, scratch_base, left);
            return input * input * input;
        }
        case NODE_SQRT:
            return (float)sqrt((double)read_value(scratch, scratch_base, left));
        case NODE_LEAKY_RELU: {
            float input = read_value(scratch, scratch_base, left);
            return input > 0.0f ? input : input * (float)value_a;
        }
        case NODE_RECIPROCAL:
            return divide_float(1.0f, read_value(scratch, scratch_base, left));
        case NODE_NEGATE:
            return -read_value(scratch, scratch_base, left);
        case NODE_SQUEEZE: {
            float clamped = clamp_java(read_value(scratch, scratch_base, left), -1.0f, 1.0f);
            return clamped / 2.0f - divide_float(clamped * clamped * clamped, 24.0f);
        }
        case NODE_LOG:
            return (float)log((double)read_value(scratch, scratch_base, left));
        case NODE_SIGN: {
            float input = read_value(scratch, scratch_base, left);
            return input > 0.0f ? 1.0f : (input < 0.0f ? -1.0f : input);
        }
        case NODE_GRADIENT:
            return gradient_value(node_ints, node_values, node, x, y, z);
        case NODE_RANGE_CHOICE: {
            float input = read_value(scratch, scratch_base, left);
            return input >= (float)value_a && input < (float)value_b
                    ? read_value(scratch, scratch_base, right)
                    : read_value(scratch, scratch_base, extra_a);
        }
        case NODE_NOISE: {
            /* shift_b reads its noise at (z, x, 0). */
            double sample_x = (double)(extra_b != 0 ? z : x);
            double sample_y = (double)(extra_b != 0 ? x : y);
            double sample_z = (double)(extra_b != 0 ? 0 : z);
            return noise_stack(stack_ints, layer_ints, layer_values, noise_values, permutations, extra_a,
                    sample_x, sample_y, sample_z, value_a, value_b, mode);
        }
        case NODE_SHIFTED_NOISE: {
            double sample_x = (double)x * value_a + (double)read_value(scratch, scratch_base, left);
            double sample_y = (double)y * value_b;
            if (right >= 0) {
                sample_y += (double)scratch[scratch_base + right];
            }
            double sample_z = (double)z * value_a + (double)read_value(scratch, scratch_base, extra_a);
            return noise_stack(stack_ints, layer_ints, layer_values, noise_values, permutations, extra_b,
                    sample_x, sample_y, sample_z, 1.0, 1.0, SAMPLE_POINT);
        }
        case NODE_TECTONIC_NOISE: {
            float shift_x = read_value(scratch, scratch_base, left);
            float shift_z = read_value(scratch, scratch_base, right);
            float scale = (float)value_a;
            int smooth_volume = mode == SAMPLE_VOLUME && extra_b != 0;
            double sample_x;
            double sample_z;
            if (smooth_volume) {
                sample_x = ((double)x + (double)shift_x) * (double)scale;
                sample_z = ((double)z + (double)shift_z) * (double)scale;
            } else if (mode == SAMPLE_VOLUME) {
                sample_x = (double)x * (double)scale + (double)shift_x;
                sample_z = (double)z * (double)scale + (double)shift_z;
            } else {
                sample_x = (double)((float)x * scale + shift_x);
                sample_z = (double)((float)z * scale + shift_z);
            }
            float result = noise_stack(stack_ints, layer_ints, layer_values, noise_values, permutations, extra_a,
                    sample_x, 0.0, sample_z, 1.0, 1.0, SAMPLE_POINT) * (float)value_b;
            /* The smooth sampler of Tectonic drops the offset in its volume path. */
            return smooth_volume ? result : result + (float)value_c;
        }
        case NODE_SPLINE:
            return spline_value(spline_ints, spline_locations, spline_value_nodes, spline_derivatives, scratch,
                    scratch_base, extra_a);
        case NODE_INTERPOLATED:
            return read_value(scratch, scratch_base, left);
        case NODE_END_ISLAND:
            return end_island_density(noise_values, permutations, extra_a, x, z);
        case NODE_LERP: {
            float alpha = read_value(scratch, scratch_base, left);
            float first = read_value(scratch, scratch_base, right);
            float second = read_value(scratch, scratch_base, extra_a);
            return alpha == 0.0f ? first : (alpha == 1.0f ? second : first + alpha * (second - first));
        }
        case NODE_POW:
            return (float)pow((double)read_value(scratch, scratch_base, left),
                    (double)read_value(scratch, scratch_base, right));
        case NODE_ROUND: {
            float input = read_value(scratch, scratch_base, left);
            if (right < 0) {
                return round_value(input, extra_b);
            }
            float multiple = scratch[scratch_base + right];
            return multiple == 0.0f ? input : round_value(divide_float(input, multiple), extra_b) * multiple;
        }
        case NODE_DISTANCE_TO_POINT:
            return distance_value(extra_b, (float)((int)value_a - x), (float)((int)value_b - y),
                    (float)((int)value_c - z));
        default:
            return 0.0f;
    }
}

static void evaluate_graph_nodes(GRAPH_PARAMS,
                                 __global float* scratch,
                                 int scratch_base,
                                 int x,
                                 int y,
                                 int z,
                                 int mode,
                                 int node_count,
                                 int required_usage) {
    for (int node = 0; node < node_count; node++) {
        if ((node_ints[node * NODE_STRIDE + NODE_USAGE] & required_usage) == 0) {
            continue;
        }
        scratch[scratch_base + node] = evaluate_node(GRAPH_ARGS, scratch, scratch_base, node, x, y, z, mode);
    }
}

static int align_to_cpu_grid(int value) {
    return floor_div_int(value, 4) * 4;
}

/* find_top_surface, or for any other surface function its floored value at y = 0. */
static int surface_level(GRAPH_PARAMS,
                         __global float* scratch,
                         int scratch_base,
                         int node_count,
                         int root_node,
                         int upper_node,
                         int lower_bound,
                         int cell_height,
                         int x,
                         int z) {
    if (cell_height <= 0) {
        evaluate_graph_nodes(GRAPH_ARGS, scratch, scratch_base, x, 0, z, SAMPLE_POINT, node_count,
                USAGE_PRELIMINARY_DENSITY);
        return floor_int(scratch[scratch_base + root_node]);
    }
    evaluate_graph_nodes(GRAPH_ARGS, scratch, scratch_base, x, 0, z, SAMPLE_POINT, node_count,
            USAGE_PRELIMINARY_UPPER);
    float upper = scratch[scratch_base + upper_node];
    int top_y = floor_int(divide_float(upper, (float)cell_height)) * cell_height;
    if (top_y > lower_bound) {
        for (int y = top_y; y >= lower_bound; y -= cell_height) {
            evaluate_graph_nodes(GRAPH_ARGS, scratch, scratch_base, x, y, z, SAMPLE_POINT, node_count,
                    USAGE_PRELIMINARY_DENSITY);
            if (scratch[scratch_base + root_node] > 0.0f) {
                return y;
            }
        }
    }
    return lower_bound;
}

__kernel void roadweaver_coarse_height_sample(
        __global const int* params,
        GRAPH_PARAMS,
        __global float* scratch,
        __global int* heights
) {
    int index = get_global_id(0);
    if (index >= params[PARAM_SAMPLE_COUNT]) {
        return;
    }

    int sample_width = params[PARAM_SAMPLE_WIDTH];
    int sample_x = index % sample_width;
    int sample_z = index / sample_width;
    int x = align_to_cpu_grid(params[PARAM_MIN_X] + sample_x * params[PARAM_STEP]);
    int z = align_to_cpu_grid(params[PARAM_MIN_Z] + sample_z * params[PARAM_STEP]);
    int node_count = params[PARAM_NODE_COUNT];
    heights[index] = surface_level(GRAPH_ARGS, scratch, index * node_count, node_count, params[PARAM_ROOT_NODE],
            params[PARAM_UPPER_NODE], params[PARAM_LOWER_BOUND], params[PARAM_SURFACE_CELL_HEIGHT], x, z);
}

static int lattice_point_index(__global const int* params, int cell_x, int cell_y, int cell_z) {
    int lattice_xz = params[ACC_CELL_COUNT_XZ] + 1;
    int lattice_y = params[ACC_CELL_COUNT_Y] + 1;
    return (cell_x * lattice_xz + cell_z) * lattice_y + cell_y;
}

static float lattice_value(__global const int* params,
                           __global const float* lattice,
                           int chunk_index,
                           int slot,
                           int point) {
    int index = (chunk_index * params[ACC_INTERPOLATOR_COUNT] + slot) * params[ACC_LATTICE_POINTS] + point;
    return lattice[index];
}

/* InterpolatedFunction in a block volume: the value is stepped up the cell, as the CPU does. */
static float interpolated_value(__global const int* params,
                                __global const float* lattice,
                                int chunk_index,
                                int slot,
                                int cell_width,
                                int cell_height,
                                int local_x,
                                int local_y,
                                int local_z) {
    int cell_x = local_x / cell_width;
    int cell_y = local_y / cell_height;
    int cell_z = local_z / cell_width;
    int in_cell_x = local_x - cell_x * cell_width;
    int in_cell_y = local_y - cell_y * cell_height;
    int in_cell_z = local_z - cell_z * cell_width;
    /* All interpolators share the lattice width; taller cells skip lattice rows. */
    int step_y = cell_height / params[ACC_CELL_HEIGHT];
    int lower_y = cell_y * step_y;
    int upper_y = min(lower_y + step_y, params[ACC_CELL_COUNT_Y]);

    float v000 = lattice_value(params, lattice, chunk_index, slot,
            lattice_point_index(params, cell_x, lower_y, cell_z));
    float v100 = lattice_value(params, lattice, chunk_index, slot,
            lattice_point_index(params, cell_x + 1, lower_y, cell_z));
    float v010 = lattice_value(params, lattice, chunk_index, slot,
            lattice_point_index(params, cell_x, upper_y, cell_z));
    float v110 = lattice_value(params, lattice, chunk_index, slot,
            lattice_point_index(params, cell_x + 1, upper_y, cell_z));
    float v001 = lattice_value(params, lattice, chunk_index, slot,
            lattice_point_index(params, cell_x, lower_y, cell_z + 1));
    float v101 = lattice_value(params, lattice, chunk_index, slot,
            lattice_point_index(params, cell_x + 1, lower_y, cell_z + 1));
    float v011 = lattice_value(params, lattice, chunk_index, slot,
            lattice_point_index(params, cell_x, upper_y, cell_z + 1));
    float v111 = lattice_value(params, lattice, chunk_index, slot,
            lattice_point_index(params, cell_x + 1, upper_y, cell_z + 1));

    float alpha_z = (float)in_cell_z * divide_float(1.0f, (float)cell_width);
    float alpha_x = (float)in_cell_x * divide_float(1.0f, (float)cell_width);
    float v00 = lerp_float(alpha_z, v000, v001);
    float v01 = lerp_float(alpha_z, v010, v011);
    float v10 = lerp_float(alpha_z, v100, v101);
    float v11 = lerp_float(alpha_z, v110, v111);
    float bottom = lerp_float(alpha_x, v00, v10);
    float top = lerp_float(alpha_x, v01, v11);
    float value_step = (top - bottom) * divide_float(1.0f, (float)cell_height);
    float value = bottom + value_step * 0.0f;
    for (int i = 0; i < in_cell_y; i++) {
        value += value_step;
    }
    return value;
}

static void evaluate_graph_interpolated(__global const int* params,
                                        GRAPH_PARAMS,
                                        __global const float* lattice,
                                        __global float* scratch,
                                        int scratch_base,
                                        int chunk_index,
                                        int local_x,
                                        int local_z,
                                        int x,
                                        int y,
                                        int z) {
    int node_count = params[ACC_NODE_COUNT];
    for (int node = 0; node < node_count; node++) {
        int int_base = node * NODE_STRIDE;
        if ((node_ints[int_base + NODE_USAGE] & USAGE_FINAL_DENSITY) == 0) {
            continue;
        }
        float result;
        if (node_ints[int_base] == NODE_INTERPOLATED) {
            result = interpolated_value(params, lattice, chunk_index, node_ints[int_base + NODE_EXTRA_A],
                    (int)node_values[node * 4], (int)node_values[node * 4 + 1],
                    local_x, y - params[ACC_MIN_Y], local_z);
        } else {
            result = evaluate_node(GRAPH_ARGS, scratch, scratch_base, node, x, y, z, SAMPLE_VOLUME);
        }
        scratch[scratch_base + node] = result;
    }
}

static int global_status_level(__global const int* params, int y) {
    return y < params[ACC_LAVA_THRESHOLD] ? params[ACC_LAVA_LEVEL] : params[ACC_SEA_LEVEL];
}

static int global_status_kind(__global const int* params, int y) {
    return y < params[ACC_LAVA_THRESHOLD] ? FLUID_LAVA : params[ACC_DEFAULT_FLUID_KIND];
}

static int status_state_kind(int level, int kind, int y) {
    return y < level ? kind : FLUID_AIR;
}

static int global_state_kind(__global const int* params, int y) {
    return status_state_kind(global_status_level(params, y), global_status_kind(params, y), y);
}

static int material_mask_for_kind(__global const int* params, int kind) {
    if (kind == FLUID_AIR) {
        return 0;
    }
    return kind == FLUID_LAVA ? params[ACC_LAVA_MASK] : params[ACC_DEFAULT_FLUID_MASK];
}

static double map_unclamped(double value,
                            double old_start,
                            double old_end,
                            double new_start,
                            double new_end) {
    return lerp((value - old_start) / (old_end - old_start), new_start, new_end);
}

/* NoiseBasedAquifer.computeFluid. */
static void compute_aquifer_status(__global const int* params,
                                   GRAPH_PARAMS,
                                   __global const int* point_preliminary_indices,
                                   __global const int* preliminary_surfaces,
                                   __global float* scratch,
                                   int scratch_base,
                                   int aquifer_index,
                                   int x,
                                   int y,
                                   int z,
                                   __private int* result_level,
                                   __private int* result_kind) {
    int global_level = global_status_level(params, y);
    int global_kind = global_status_kind(params, y);
    int minimum_surface = 2147483647;
    int upper_y = y + 12;
    int lower_y = y - 12;
    int has_surface_fluid = 0;

    for (int offset_index = 0; offset_index < 13; offset_index++) {
        int offset_x = AQUIFER_SURFACE_OFFSETS[offset_index * 2];
        int offset_z = AQUIFER_SURFACE_OFFSETS[offset_index * 2 + 1];
        int preliminary_index = point_preliminary_indices[aquifer_index * 13 + offset_index];
        int preliminary = preliminary_surfaces[preliminary_index];
        int surface_with_margin = preliminary + 8;
        int center = offset_x == 0 && offset_z == 0;
        if (center && lower_y > surface_with_margin) {
            *result_level = global_level;
            *result_kind = global_kind;
            return;
        }

        int above_surface = upper_y > surface_with_margin;
        if (above_surface || center) {
            int sampled_level = global_status_level(params, surface_with_margin);
            int sampled_kind = global_status_kind(params, surface_with_margin);
            if (status_state_kind(sampled_level, sampled_kind, surface_with_margin) != FLUID_AIR) {
                if (center) {
                    has_surface_fluid = 1;
                }
                if (above_surface) {
                    *result_level = sampled_level;
                    *result_kind = sampled_kind;
                    return;
                }
            }
        }
        minimum_surface = min(minimum_surface, preliminary);
    }

    int node_count = params[ACC_NODE_COUNT];
    evaluate_graph_nodes(GRAPH_ARGS, scratch, scratch_base, x, y, z, SAMPLE_POINT, node_count,
            USAGE_FLOODEDNESS | USAGE_EXCLUSION);
    double lower_threshold;
    double upper_threshold;
    if (scratch[scratch_base + params[ACC_ROOT_EXCLUSION]] > 0.0f) {
        lower_threshold = -1.0;
        upper_threshold = -1.0;
    } else {
        int distance_from_surface = minimum_surface + 8 - y;
        double surface_influence = has_surface_fluid
                ? clamped_map((double)distance_from_surface, 0.0, 64.0, 1.0, 0.0)
                : 0.0;
        double floodedness = clamp_double((double)scratch[scratch_base + params[ACC_ROOT_FLOODEDNESS]], -1.0, 1.0);
        double upper = map_unclamped(surface_influence, 1.0, 0.0, -0.3, 0.8);
        double lower = map_unclamped(surface_influence, 1.0, 0.0, -0.8, 0.4);
        lower_threshold = floodedness - lower;
        upper_threshold = floodedness - upper;
    }

    int fluid_level;
    if (upper_threshold > 0.0) {
        fluid_level = global_level;
    } else if (lower_threshold > 0.0) {
        int grid_x = floor_div_int(x, 16);
        int grid_y = floor_div_int(y, 40);
        int grid_z = floor_div_int(z, 16);
        evaluate_graph_nodes(GRAPH_ARGS, scratch, scratch_base, grid_x, grid_y, grid_z, SAMPLE_POINT, node_count,
                USAGE_SPREAD);
        float spread = scratch[scratch_base + params[ACC_ROOT_SPREAD]] * 10.0f;
        int quantized = floor_int((double)spread / 3.0) * 3;
        fluid_level = min(minimum_surface, grid_y * 40 + 20 + quantized);
    } else {
        fluid_level = params[ACC_WAY_BELOW_MIN_Y];
    }

    int fluid_kind = global_kind;
    if (fluid_level <= -10
            && fluid_level != params[ACC_WAY_BELOW_MIN_Y]
            && global_kind != FLUID_LAVA) {
        int grid_x = floor_div_int(x, 64);
        int grid_y = floor_div_int(y, 40);
        int grid_z = floor_div_int(z, 64);
        evaluate_graph_nodes(GRAPH_ARGS, scratch, scratch_base, grid_x, grid_y, grid_z, SAMPLE_POINT, node_count,
                USAGE_LAVA);
        if (fabs((double)scratch[scratch_base + params[ACC_ROOT_LAVA]]) > 0.3) {
            fluid_kind = FLUID_LAVA;
        }
    }
    *result_level = fluid_level;
    *result_kind = fluid_kind;
}

static int aquifer_point_index(__global const int* params,
                               __global const int* chunks,
                               __global const int* aquifer_point_indices,
                               int chunk_index,
                               int grid_x,
                               int grid_y,
                               int grid_z) {
    int chunk_x = chunks[chunk_index * 2];
    int chunk_z = chunks[chunk_index * 2 + 1];
    int x_index = grid_x - (chunk_x - 1);
    int y_index = grid_y - params[ACC_AQUIFER_MIN_GRID_Y];
    int z_index = grid_z - (chunk_z - 1);
    int point = (y_index * 3 + z_index) * 3 + x_index;
    return aquifer_point_indices[chunk_index * params[ACC_AQUIFER_POINTS] + point];
}

static double aquifer_similarity(int first_distance, int second_distance) {
    return 1.0 - (double)(second_distance - first_distance) / 25.0;
}

static double aquifer_pressure(int y,
                               int first_level,
                               int first_kind,
                               int second_level,
                               int second_kind,
                               double barrier) {
    int first_state = status_state_kind(first_level, first_kind, y);
    int second_state = status_state_kind(second_level, second_kind, y);
    if ((first_state == FLUID_LAVA && second_state == FLUID_WATER)
            || (first_state == FLUID_WATER && second_state == FLUID_LAVA)) {
        return 2.0;
    }
    int level_difference = first_level - second_level;
    if (level_difference < 0) {
        level_difference = -level_difference;
    }
    if (level_difference == 0) {
        return 0.0;
    }

    double midpoint = 0.5 * (double)(first_level + second_level);
    double offset = (double)y + 0.5 - midpoint;
    double half_difference = (double)level_difference / 2.0;
    double remaining = half_difference - fabs(offset);
    double shaped;
    if (offset > 0.0) {
        shaped = remaining > 0.0 ? remaining / 1.5 : remaining / 2.5;
    } else {
        double shifted = 3.0 + remaining;
        shaped = shifted > 0.0 ? shifted / 3.0 : shifted / 10.0;
    }
    double barrier_value = shaped < -2.0 || shaped > 2.0 ? 0.0 : barrier;
    return 2.0 * (barrier_value + shaped);
}

/* NoiseBasedAquifer.computeSubstance for a block the density leaves open. */
static int aquifer_material_mask(__global const int* params,
                                 GRAPH_PARAMS,
                                 __global const int* chunks,
                                 __global const int* aquifer_positions,
                                 __global const int* aquifer_point_indices,
                                 __global const int* aquifer_status,
                                 __global float* scratch,
                                 int scratch_base,
                                 int chunk_index,
                                 int x,
                                 int y,
                                 int z,
                                 double density) {
    if (y > aquifer_status[params[ACC_AQUIFER_UNIQUE_POINTS] * 2 + chunk_index]) {
        return material_mask_for_kind(params, global_state_kind(params, y));
    }
    if (global_state_kind(params, y) == FLUID_LAVA) {
        return params[ACC_LAVA_MASK];
    }

    int base_grid_x = floor_div_int(x - 5, 16);
    int base_grid_y = floor_div_int(y + 1, 12);
    int base_grid_z = floor_div_int(z - 5, 16);
    int distance0 = 2147483647;
    int distance1 = 2147483647;
    int distance2 = 2147483647;
    int point0 = -1;
    int point1 = -1;
    int point2 = -1;

    for (int x_offset = 0; x_offset <= 1; x_offset++) {
        for (int y_offset = -1; y_offset <= 1; y_offset++) {
            for (int z_offset = 0; z_offset <= 1; z_offset++) {
                int point = aquifer_point_index(
                        params, chunks, aquifer_point_indices, chunk_index,
                        base_grid_x + x_offset,
                        base_grid_y + y_offset,
                        base_grid_z + z_offset);
                int position_base = point * 3;
                int dx = aquifer_positions[position_base] - x;
                int dy = aquifer_positions[position_base + 1] - y;
                int dz = aquifer_positions[position_base + 2] - z;
                int distance = dx * dx + dy * dy + dz * dz;
                if (distance0 >= distance) {
                    point2 = point1;
                    distance2 = distance1;
                    point1 = point0;
                    distance1 = distance0;
                    point0 = point;
                    distance0 = distance;
                } else if (distance1 >= distance) {
                    point2 = point1;
                    distance2 = distance1;
                    point1 = point;
                    distance1 = distance;
                } else if (distance2 >= distance) {
                    point2 = point;
                    distance2 = distance;
                }
            }
        }
    }

    int level0 = aquifer_status[point0 * 2];
    int kind0 = aquifer_status[point0 * 2 + 1];
    int state0 = status_state_kind(level0, kind0, y);
    double similarity01 = aquifer_similarity(distance0, distance1);
    if (similarity01 <= 0.0) {
        return material_mask_for_kind(params, state0);
    }
    if (state0 == FLUID_WATER && global_state_kind(params, y - 1) == FLUID_LAVA) {
        return material_mask_for_kind(params, state0);
    }

    int level1 = aquifer_status[point1 * 2];
    int kind1 = aquifer_status[point1 * 2 + 1];
    /* The barrier noise is only needed between two aquifers, so it is sampled here and not with the density. */
    evaluate_graph_nodes(GRAPH_ARGS, scratch, scratch_base, x, y, z, SAMPLE_POINT, params[ACC_NODE_COUNT],
            USAGE_BARRIER);
    double barrier = (double)scratch[scratch_base + params[ACC_ROOT_BARRIER]];
    double pressure01 = similarity01 * aquifer_pressure(y, level0, kind0, level1, kind1, barrier);
    if (density + pressure01 > 0.0) {
        return params[ACC_DEFAULT_BLOCK_MASK];
    }

    int level2 = aquifer_status[point2 * 2];
    int kind2 = aquifer_status[point2 * 2 + 1];
    double similarity02 = aquifer_similarity(distance0, distance2);
    if (similarity02 > 0.0) {
        double pressure02 = similarity01 * similarity02 * aquifer_pressure(y, level0, kind0, level2, kind2, barrier);
        if (density + pressure02 > 0.0) {
            return params[ACC_DEFAULT_BLOCK_MASK];
        }
    }

    double similarity12 = aquifer_similarity(distance1, distance2);
    if (similarity12 > 0.0) {
        double pressure12 = similarity01 * similarity12 * aquifer_pressure(y, level1, kind1, level2, kind2, barrier);
        if (density + pressure12 > 0.0) {
            return params[ACC_DEFAULT_BLOCK_MASK];
        }
    }
    return material_mask_for_kind(params, state0);
}

static int classify_accurate_material(__global const int* params,
                                      GRAPH_PARAMS,
                                      __global const int* chunks,
                                      __global const int* aquifer_positions,
                                      __global const int* aquifer_point_indices,
                                      __global const int* aquifer_status,
                                      __global float* scratch,
                                      int scratch_base,
                                      int chunk_index,
                                      int x,
                                      int y,
                                      int z) {
    float density = scratch[scratch_base + params[ACC_ROOT_FINAL_DENSITY]];
    if (density > 0.0f) {
        return params[ACC_DEFAULT_BLOCK_MASK];
    }
    if (params[ACC_AQUIFERS_ENABLED] == 0) {
        return material_mask_for_kind(params, global_state_kind(params, y));
    }
    return aquifer_material_mask(params, GRAPH_ARGS, chunks, aquifer_positions, aquifer_point_indices,
            aquifer_status, scratch, scratch_base, chunk_index, x, y, z, (double)density);
}

__kernel void roadweaver_accurate_lattice(
        __global const int* params,
        __global const int* chunks,
        __global const int* lattice_references,
        GRAPH_PARAMS,
        __global const int* interpolated_nodes,
        __global float* lattice,
        __global float* scratch
) {
    int work_index = get_global_id(0);
    int lattice_points = params[ACC_LATTICE_POINTS];
    int index = params[ACC_SPARSE_LATTICE] != 0 ? lattice_references[work_index] : work_index;
    int chunk_index = index / lattice_points;
    if (chunk_index >= params[ACC_CHUNK_COUNT]) {
        return;
    }
    int point = index - chunk_index * lattice_points;
    int lattice_y = params[ACC_CELL_COUNT_Y] + 1;
    int lattice_xz = params[ACC_CELL_COUNT_XZ] + 1;
    int cell_y = point % lattice_y;
    int horizontal = point / lattice_y;
    int cell_z = horizontal % lattice_xz;
    int cell_x = horizontal / lattice_xz;
    int x = chunks[chunk_index * 2] * 16 + cell_x * params[ACC_CELL_WIDTH];
    int local_y = cell_y * params[ACC_CELL_HEIGHT];
    int y = params[ACC_MIN_Y] + local_y;
    int z = chunks[chunk_index * 2 + 1] * 16 + cell_z * params[ACC_CELL_WIDTH];
    int scratch_base = work_index * params[ACC_NODE_COUNT];
    int slot_count = params[ACC_INTERPOLATOR_COUNT];

    int usage = 0;
    for (int slot = 0; slot < slot_count; slot++) {
        int node = interpolated_nodes[slot];
        if (local_y % (int)node_values[node * 4 + 1] == 0) {
            usage |= 1 << (USAGE_LATTICE_SHIFT + node_ints[node * NODE_STRIDE + NODE_EXTRA_B]);
        }
    }
    evaluate_graph_nodes(GRAPH_ARGS, scratch, scratch_base, x, y, z, SAMPLE_VOLUME, params[ACC_NODE_COUNT], usage);

    for (int slot = 0; slot < slot_count; slot++) {
        int node = interpolated_nodes[slot];
        if (local_y % (int)node_values[node * 4 + 1] == 0) {
            int input = node_ints[node * NODE_STRIDE + NODE_LEFT];
            lattice[(chunk_index * slot_count + slot) * lattice_points + point] = scratch[scratch_base + input];
        }
    }
}

__kernel void roadweaver_accurate_preliminary_init(
        __global const int* params,
        __global int* preliminary_surfaces
) {
    int index = get_global_id(0);
    preliminary_surfaces[index] = params[ACC_SURFACE_LOWER_BOUND];
}

__kernel void roadweaver_accurate_preliminary(
        __global const int* params,
        __global const int* preliminary_positions,
        GRAPH_PARAMS,
        __global float* scratch,
        __global int* preliminary_surfaces
) {
    int index = get_global_id(0);
    if (index >= params[ACC_PRELIMINARY_POINT_COUNT]) {
        return;
    }
    int node_count = params[ACC_NODE_COUNT];
    preliminary_surfaces[index] = surface_level(GRAPH_ARGS, scratch, index * node_count, node_count,
            params[ACC_ROOT_PRELIMINARY_DENSITY], params[ACC_ROOT_PRELIMINARY_UPPER],
            params[ACC_SURFACE_LOWER_BOUND], params[ACC_SURFACE_CELL_HEIGHT],
            preliminary_positions[index * 2], preliminary_positions[index * 2 + 1]);
}

__kernel void roadweaver_accurate_aquifer(
        __global const int* params,
        __global const int* chunks,
        __global const int* aquifer_positions,
        __global const int* point_preliminary_indices,
        __global const int* preliminary_surfaces,
        GRAPH_PARAMS,
        __global int* aquifer_status,
        __global float* scratch
) {
    int index = get_global_id(0);
    int unique_points = params[ACC_AQUIFER_UNIQUE_POINTS];
    if (index >= unique_points) {
        int chunk_index = index - unique_points;
        if (chunk_index < params[ACC_CHUNK_COUNT]) {
            /* NoiseBasedAquifer.skipSamplingAboveY, stored after the point statuses. */
            __global const int* samples = point_preliminary_indices + unique_points * 13
                    + chunk_index * ACC_CHUNK_SURFACE_SAMPLES;
            int max_surface = preliminary_surfaces[samples[0]];
            for (int sample = 1; sample < ACC_CHUNK_SURFACE_SAMPLES; sample++) {
                max_surface = max(max_surface, preliminary_surfaces[samples[sample]]);
            }
            int skip_grid_y = floor_div_int(max_surface + 8 + 12, 12) + 1;
            aquifer_status[unique_points * 2 + chunk_index] = skip_grid_y * 12 + 11 - 1;
        }
        return;
    }
    int position_base = index * 3;
    int level;
    int kind;
    compute_aquifer_status(params, GRAPH_ARGS, point_preliminary_indices, preliminary_surfaces,
            scratch, index * params[ACC_NODE_COUNT], index,
            aquifer_positions[position_base], aquifer_positions[position_base + 1],
            aquifer_positions[position_base + 2], &level, &kind);
    aquifer_status[index * 2] = level;
    aquifer_status[index * 2 + 1] = kind;
}

__kernel void roadweaver_accurate_height_init(
        __global const int* params,
        __global int* world_surface,
        __global int* ocean_floor,
        __global int* motion_blocking
) {
    int column_index = get_global_id(0);
    world_surface[column_index] = params[ACC_MIN_Y];
    ocean_floor[column_index] = params[ACC_MIN_Y];
    motion_blocking[column_index] = params[ACC_MIN_Y];
}

__kernel void roadweaver_accurate_height_parallel(
        __global const int* params,
        __global const int* chunks,
        __global const int* columns,
        __global const int* aquifer_positions,
        __global const int* aquifer_point_indices,
        GRAPH_PARAMS,
        __global const float* lattice,
        __global const int* aquifer_status,
        __global float* scratch,
        volatile __global int* world_surface,
        volatile __global int* ocean_floor,
        volatile __global int* motion_blocking
) {
    int work_index = get_global_id(0);
    int column_index = work_index / ACC_HEIGHT_PARALLEL_LANES;
    int lane = work_index - column_index * ACC_HEIGHT_PARALLEL_LANES;
    int column_base = column_index * 3;
    int chunk_index = columns[column_base];
    if (chunk_index >= params[ACC_CHUNK_COUNT]) {
        return;
    }
    int local_x = columns[column_base + 1];
    int local_z = columns[column_base + 2];
    int x = chunks[chunk_index * 2] * 16 + local_x;
    int z = chunks[chunk_index * 2 + 1] * 16 + local_z;
    int scratch_base = work_index * params[ACC_NODE_COUNT];
    int local_world_surface = params[ACC_MIN_Y];
    int local_ocean_floor = params[ACC_MIN_Y];
    int local_motion_blocking = params[ACC_MIN_Y];
    int max_y = params[ACC_MIN_Y] + params[ACC_HEIGHT];

    for (int y = params[ACC_MIN_Y] + lane; y < max_y; y += ACC_HEIGHT_PARALLEL_LANES) {
        evaluate_graph_interpolated(params, GRAPH_ARGS, lattice, scratch, scratch_base, chunk_index,
                local_x, local_z, x, y, z);
        int material_mask = classify_accurate_material(params, GRAPH_ARGS, chunks, aquifer_positions,
                aquifer_point_indices, aquifer_status, scratch, scratch_base, chunk_index, x, y, z);
        int sample_height = y + 1;
        if ((material_mask & MATERIAL_WORLD_SURFACE) != 0) {
            local_world_surface = max(local_world_surface, sample_height);
        }
        if ((material_mask & MATERIAL_OCEAN_FLOOR) != 0) {
            local_ocean_floor = max(local_ocean_floor, sample_height);
        }
        if ((material_mask & MATERIAL_MOTION_BLOCKING) != 0) {
            local_motion_blocking = max(local_motion_blocking, sample_height);
        }
    }

    if (local_world_surface > params[ACC_MIN_Y]) {
        atomic_max(&world_surface[column_index], local_world_surface);
    }
    if (local_ocean_floor > params[ACC_MIN_Y]) {
        atomic_max(&ocean_floor[column_index], local_ocean_floor);
    }
    if (local_motion_blocking > params[ACC_MIN_Y]) {
        atomic_max(&motion_blocking[column_index], local_motion_blocking);
    }
}

__kernel void roadweaver_accurate_height(
        __global const int* params,
        __global const int* chunks,
        __global const int* columns,
        __global const int* aquifer_positions,
        __global const int* aquifer_point_indices,
        GRAPH_PARAMS,
        __global const float* lattice,
        __global const int* aquifer_status,
        __global float* scratch,
        __global int* world_surface,
        __global int* ocean_floor,
        __global int* motion_blocking
) {
    int index = get_global_id(0);
    int column_base = index * 3;
    int chunk_index = columns[column_base];
    if (chunk_index >= params[ACC_CHUNK_COUNT]) {
        return;
    }
    int local_x = columns[column_base + 1];
    int local_z = columns[column_base + 2];
    int x = chunks[chunk_index * 2] * 16 + local_x;
    int z = chunks[chunk_index * 2 + 1] * 16 + local_z;
    int scratch_base = index * params[ACC_NODE_COUNT];
    int unresolved = MATERIAL_WORLD_SURFACE | MATERIAL_OCEAN_FLOOR | MATERIAL_MOTION_BLOCKING;
    int world_surface_height = params[ACC_MIN_Y];
    int ocean_floor_height = params[ACC_MIN_Y];
    int motion_blocking_height = params[ACC_MIN_Y];
    int top_y = params[ACC_MIN_Y] + params[ACC_HEIGHT] - 1;

    for (int y = top_y; y >= params[ACC_MIN_Y]; y--) {
        evaluate_graph_interpolated(params, GRAPH_ARGS, lattice, scratch, scratch_base, chunk_index,
                local_x, local_z, x, y, z);
        int material_mask = classify_accurate_material(params, GRAPH_ARGS, chunks, aquifer_positions,
                aquifer_point_indices, aquifer_status, scratch, scratch_base, chunk_index, x, y, z);

        int height = y + 1;
        if ((unresolved & MATERIAL_WORLD_SURFACE) != 0 && (material_mask & MATERIAL_WORLD_SURFACE) != 0) {
            world_surface_height = height;
            unresolved &= ~MATERIAL_WORLD_SURFACE;
        }
        if ((unresolved & MATERIAL_OCEAN_FLOOR) != 0 && (material_mask & MATERIAL_OCEAN_FLOOR) != 0) {
            ocean_floor_height = height;
            unresolved &= ~MATERIAL_OCEAN_FLOOR;
        }
        if ((unresolved & MATERIAL_MOTION_BLOCKING) != 0 && (material_mask & MATERIAL_MOTION_BLOCKING) != 0) {
            motion_blocking_height = height;
            unresolved &= ~MATERIAL_MOTION_BLOCKING;
        }
        if (unresolved == 0) {
            break;
        }
    }

    world_surface[index] = world_surface_height;
    ocean_floor[index] = ocean_floor_height;
    motion_blocking[index] = motion_blocking_height;
}
