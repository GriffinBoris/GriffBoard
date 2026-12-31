package com.griffinboris.griffboard.voice

/**
 * Draws all three ribbons in one GPU pass. Each is a sheaf of fine threads over a soft veil, giving off a wide glow.
 * A faint nebula with dim stars drifts behind them, and speech shakes loose a few sparks.
 * The colors add up like light on the dark capsule and like ink on the white one.
 */
internal const val RIBBON_SHADER = """
uniform vec2 size;
uniform float density;
uniform float dark;
uniform float time;
// Position of the transcription pulse, or below zero while recording.
uniform float pulse;
uniform vec3 levels;
uniform vec3 flows;
uniform vec3 bodyFrom;
uniform vec3 bodyTo;
uniform vec3 vowelFrom;
uniform vec3 vowelTo;
uniform vec3 consonantFrom;
uniform vec3 consonantTo;

const float TURN = 6.2831853;

float random(float seed) { return fract(sin(seed * 127.1) * 43758.5453); }

float noise(vec2 point) {
    vec2 cell = floor(point);
    vec2 inside = fract(point);
    inside = inside * inside * (3.0 - 2.0 * inside);
    float corner = cell.x + cell.y * 57.0;
    return mix(mix(random(corner), random(corner + 1.0), inside.x),
        mix(random(corner + 57.0), random(corner + 58.0), inside.x), inside.y);
}

float swell(float across, float band) {
    if (pulse < 0.0) return 1.0;
    float distance = fract(across - pulse + band * 0.07) - 0.5;
    return 0.45 + 0.55 * exp(-distance * distance / 0.03);
}

// Offset of one thread from the middle. The spread runs from about -1 to 1 across the ribbon.
float thread(float angle, float twist, float spread) {
    return sin(angle + spread * 0.85) * (1.0 - 0.22 * spread * spread) + 0.34 * spread * twist;
}

float stroke(float distance, float width) {
    return 1.0 - smoothstep(width - 0.5 / density, width + 0.5 / density, distance);
}

vec3 pigment(vec3 color) { return dark > 0.5 ? color : 1.0 - color; }

vec3 ribbon(vec2 point, float band, float level, float flow, float waves, vec3 from, vec3 to) {
    float across = point.x / size.x;
    float ends = pow(max(sin(across * TURN / 2.0), 0.0), 1.15);
    float reach = 0.31 * size.y * level * swell(across, band) * ends;
    float angle = across * waves * TURN - flow + band * 2.1;
    float twist = sin(across * waves * 3.1 - flow * 0.55 + band);
    float offset = point.y - size.y / 2.0;
    // Threads gather when the voice rests, so each one dims to keep the line soft.
    float strength = 0.22 + 0.78 * min(level * 1.6, 1.0);
    float steepness = reach * waves * TURN / size.x;

    float light = 0.0;
    for (int index = 0; index < 9; index++) {
        float spread = (float(index) - 4.0) * 0.32;
        float slope = steepness * cos(angle + spread * 0.85);
        float distance = abs(offset - reach * thread(angle, twist, spread)) / sqrt(1.0 + slope * slope) / density;
        float share = (1.0 - 0.45 * abs(spread)) * strength;
        light += (0.24 * stroke(distance, 0.36) + 0.13 * exp(-distance * distance / 3.5)
            + 0.055 * exp(-distance / 6.0)) * share;
        if (index == 4) {
            light += (0.25 * stroke(distance, 0.5) + 0.3 * exp(-distance * distance / 10.0)
                + 0.38 * exp(-distance / 7.0)) * (0.3 + 0.7 * strength);
        }
    }

    float edge = reach * thread(angle, twist, -1.5);
    float depth = reach * thread(angle, twist, 1.7) - edge;
    float into = (offset - edge) / (abs(depth) < density ? density : depth);
    light += 0.5 * pow(clamp(1.0 - into, 0.0, 1.0), 1.3) * smoothstep(0.0, 0.12, into) * strength
        * min(abs(depth) / (6.0 * density), 1.0);

    float blend = smoothstep(0.1, 0.9, across + 0.18 * sin(time * 0.5 + band * 2.0));
    return pigment(mix(from, to, blend)) * light;
}

vec3 sparks(vec2 point) {
    vec3 light = vec3(0.0);
    for (int index = 0; index < 5; index++) {
        float seed = float(index);
        float age = time / (1.3 + random(seed)) + random(seed + 31.0);
        float life = seed + 17.0 * mod(floor(age), 64.0);
        age = fract(age);
        float across = 0.12 + 0.76 * random(life + 3.0);
        float side = random(life + 5.0) * 2.0 - 1.0;
        vec2 place = size * vec2(across + 0.03 * age * side, 0.5 + side * (0.12 + 0.26 * age));
        vec3 color = index < 2 ? bodyTo : index < 4 ? vowelTo : consonantTo;
        float level = index < 2 ? levels.x : index < 4 ? levels.y : levels.z;
        float distance = length(point - place) / density;
        float radius = 0.45 + 0.45 * random(life + 7.0);
        light += pigment(color) * level * sin(age * TURN / 2.0)
            * (stroke(distance, radius) + 0.3 * exp(-distance * distance / (6.0 * radius)));
    }
    return light;
}

vec3 galaxy(vec2 point) {
    vec2 place = point / density;
    vec2 drift = vec2(time * 1.1, time * 0.3);
    // Turning and bending each layer hides the square grid behind the noise.
    vec2 turned = vec2(0.8 * place.x - 0.6 * place.y, 0.6 * place.x + 0.8 * place.y);
    vec2 bent = turned + 14.0 * vec2(noise(place / 15.0 + 7.0), noise(place / 15.0 + 23.0));
    float cloud = 0.6 * noise((bent + drift) / 21.0 + 60.0) + 0.4 * noise((place + 0.6 * bent - drift * 1.7) / 13.0 + 40.0);
    float hue = noise((bent - drift) / 34.0 + 90.0);
    vec3 color = mix(mix(bodyFrom, bodyTo, smoothstep(0.55, 0.9, hue)), vowelFrom, smoothstep(0.55, 0.2, hue));
    vec3 light = pigment(color) * 0.3 * smoothstep(0.25, 0.85, cloud);

    vec2 cell = floor(place / 9.0);
    float seed = cell.x + cell.y * 57.0;
    vec2 star = (cell + 0.2 + 0.6 * vec2(random(seed + 11.0), random(seed + 12.0))) * 9.0;
    float twinkle = 0.55 + 0.45 * sin(time * (0.6 + random(seed + 13.0)) + seed);
    float shown = step(0.55, random(seed + 14.0));
    light += pigment(mix(vowelTo, consonantTo, random(seed + 15.0))) * 0.5 * shown * twinkle
        * stroke(length(place - star), 0.35);

    float voice = (levels.x + levels.y + levels.z) / 3.0;
    return light * (0.6 + 0.6 * voice);
}

vec4 main(vec2 point) {
    vec3 light = ribbon(point, 0.0, levels.x, flows.x, 1.1, bodyFrom, bodyTo)
        + ribbon(point, 1.0, levels.y, flows.y, 1.9, vowelFrom, vowelTo)
        + ribbon(point, 2.0, levels.z, flows.z, 3.2, consonantFrom, consonantTo);
    float across = point.x / size.x;
    light = (light + galaxy(point)) * smoothstep(0.0, 0.2, across) * smoothstep(1.0, 0.8, across);
    light += sparks(point);
    // Everything fades out before the edge, so the glow never ends in a hard line.
    float rim = 14.0 * density;
    light *= smoothstep(0.0, rim, point.y) * smoothstep(0.0, rim, size.y - point.y);

    // Overlapping inks turn muddy sooner than overlapping lights wash out.
    vec3 remaining = exp(-light * (dark > 0.5 ? 1.0 : 0.55));
    if (dark > 0.5) {
        vec3 glow = 1.0 - remaining;
        return vec4(glow, max(glow.r, max(glow.g, glow.b)));
    }
    float clear = min(remaining.r, min(remaining.g, remaining.b));
    return vec4(remaining - clear, 1.0 - clear);
}
"""
