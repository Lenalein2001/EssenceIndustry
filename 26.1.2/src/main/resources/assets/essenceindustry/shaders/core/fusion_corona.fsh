#version 330

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
in float sphericalVertexDistance;
in float cylindricalVertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

const float TAU = 6.28318530718;

void main() {
    float clock = dot(round(vertexColor.rg * 255.0), vec2(256.0, 1.0)) / 65536.0;
    float t = TAU * clock;
    float u = TAU * texCoord0.x;
    float y = 2.0 * texCoord0.y - 1.0;
    // Integer cycles close both the vessel seam and the animation loop.
    float surge = 0.5 + 0.5 * cos(4.0*u - 4.0*t);
    float bend = 0.055*sin(6.0*u - 4.0*t) + 0.024*sin(15.0*u - 9.0*t);
    float d = y - bend;
    float a = sin(5.0*u - 5.0*t + 0.52*sin(3.0*u - 2.0*t));
    float b = cos(7.0*u + 3.0*t + 0.36*sin(9.0*u - 6.0*t));
    float wave = texture(Sampler0, vec2(fract(4.0*texCoord0.x - 3.0*clock),
                         clamp(0.5 + 0.39*d + 0.08*b, 0.0, 1.0))).a;
    float radius = 0.41 + 0.036*a + 0.07*wave;
    float envelope = exp(-d*d/(radius*radius)) * (1.0 - smoothstep(0.70, 1.0, abs(y)));
    float gap = min(abs(d - 0.32*a), abs(d - 0.43*b));
    float width = 0.031 + min(0.12, fwidth(gap));
    float arcs = (1.0 - smoothstep(0.0, width, gap)) * (0.031 / width);
    vec3 light = mix(vec3(0.30,0.10,0.91), vec3(0.025,0.54,1.0), exp(-7.0*d*d));
    light *= 0.39 + 0.28*wave + 0.18*surge;
    light += vec3(0.28,0.68,0.94) * arcs * (0.23 + 0.77*surge);
    light += vec3(0.76,0.89,1.0) * exp(-48.0*d*d);
    light = mix(light, vec3(1.0,0.44,0.085)*(0.8 + arcs + wave), vertexColor.b);
    // Fog attenuates this additive pass to black. It must not add the sky colour.
    fragColor = apply_fog(vec4(light, envelope*vertexColor.a)*ColorModulator,
        sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart,
        FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, vec4(0.0,0.0,0.0,1.0));
}
