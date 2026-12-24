#type vertex
#include shaders/libs/blit.vsh

#type fragment
#version 330 core

in vec2 texCoords;

out vec4 fragColor;

uniform sampler2D colorTex;
uniform float horizontalFov;
uniform float aspectRatio;
uniform float strength = 1.0f;
uniform float scale = 1.0f;

void main() {
    //normalized device coordinates uv
    vec2 ndc = texCoords * 2.0f - 1.0f;

    //apply zoom/crop scaling and adjust for aspect ratio
    //dividing by scale zooms in to crop out the pinched top/bottom corners
    float halfTanFov = tan(horizontalFov * 0.5f);
    vec2 paniniCoord = (ndc / scale) * vec2(halfTanFov, halfTanFov / aspectRatio);

    //inverse Panini Projection
    //solve for the horizontal angle (theta) from the projected x coordinate
    float k = paniniCoord.x / (strength + 1.0f);
    float d2 = strength * strength;
    float k2 = k * k;

    //quadratic solution for cos(theta)
    float disc = max(0.0f, k2 * d2 - (k2 + 1.0f) * (k2 * d2 - 1.0f));
    float cosTheta = (-k2 * strength + sqrt(disc)) / (k2 + 1.0f);

    //recover sin(theta) preserving the sign of x
    float sinTheta = sign(paniniCoord.x) * sqrt(max(0.0f, 1.0f - cosTheta * cosTheta));
    float tanTheta = sinTheta / max(cosTheta, 1e-5f);

    //convert cylindrical coordinates back to rectilinear plane coordinates
    //vertical height scales proportionally to (cosTheta + strength) / (strength + 1)
    float rectX = tanTheta;
    float rectY = paniniCoord.y * (strength + 1.0f) / (cosTheta + strength);

    //map rectilinear coordinates back to [0, 1] texture UVs
    vec2 sampleUV;
    sampleUV.x = (rectX / halfTanFov) * 0.5f + 0.5f;
    sampleUV.y = (rectY / (halfTanFov / aspectRatio)) * 0.5f + 0.5f;

    //render black if outside the source texture bounds
    if (sampleUV.x < 0.0f || sampleUV.x > 1.0f || sampleUV.y < 0.0f || sampleUV.y > 1.0f)
        fragColor = vec4(0.0f, 0.0f, 0.0f, 1.0f);
    else
        fragColor = texture(colorTex, sampleUV);
}
