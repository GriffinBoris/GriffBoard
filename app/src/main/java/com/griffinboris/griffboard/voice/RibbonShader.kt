package com.griffinboris.griffboard.voice

/**
 * Draws the whole recording capsule in one GPU pass: four soft ribbons over a drifting river of stardust.
 * On the dark capsule everything gives off light. The light capsule is a sunrise, with starry night at the left
 * and warm sunlight at the right, so the same dust and ribbons glow on one side and tint the light on the other.
 */
internal const val RIBBON_SHADER = """
uniform vec2 size;
// Pixels per design dp. The picture was designed 56 dp high and scales with the height.
uniform float unit;
uniform float dark;
uniform float time;
// Position of the transcription pulse, or below zero while recording.
uniform float pulse;
// Where the ribbons end, from 0 to 1 across the capsule. The controls sit to the right of it.
uniform float end;
uniform vec3 levels;
uniform vec3 flows;
uniform vec3 bodyFrom;
uniform vec3 bodyTo;
uniform vec3 vowelFrom;
uniform vec3 vowelTo;
uniform vec3 consonantFrom;
uniform vec3 consonantTo;
uniform vec3 wholeFrom;
uniform vec3 wholeTo;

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

// Three layers of noise. Turning the largest one hides the square grid behind it.
float cloud(vec2 place) {
    return 0.55 * noise(vec2(0.8 * place.x - 0.6 * place.y, 0.6 * place.x + 0.8 * place.y) + 60.0)
        + 0.29 * noise(place * 2.1 + 17.0) + 0.16 * noise(place * 4.3 + 91.0);
}

// 1 while recording. While transcribing, a bump that travels along the capsule.
float swell(float across, float band) {
    if (pulse < 0.0) return 1.0;
    float distance = fract(across - pulse + band * 0.07) - 0.5;
    return 0.45 + 0.55 * exp(-distance * distance / 0.03);
}

float stroke(float distance, float width) {
    return 1.0 - smoothstep(width - 0.5 / unit, width + 0.5 / unit, distance);
}

// Turns a color into the amount of light (dark theme) or absorbed ink (light theme) to add up.
vec3 pigment(vec3 color) { return dark > 0.5 ? color : 1.0 - color; }

vec3 ribbon(float offset, float across, float band, float level, float flow, float waves, vec3 from, vec3 to) {
    float reach = 1.5 + 17.0 * level * swell(across, band);
    float calm = smoothstep(0.1, 0.32, across) * smoothstep(end, end - 0.2, across);
    vec3 light = vec3(0.0);
    for (int index = 0; index < 4; index++) {
        float spread = (float(index) - 1.5) / 1.5;
        float phase = across * waves * TURN - flow + band * 2.1 + spread * 0.7;
        float distance = abs(offset - reach * calm * sin(phase) * (1.0 - 0.25 * spread * spread));
        light += pigment(mix(from, to, 0.5 + 0.5 * sin(across * 6.0 + spread + time * 0.3)))
            * (0.21 * exp(-distance * distance / 6.0) + 0.14 * exp(-distance * distance / 24.0) + 0.08 * exp(-distance / 9.5));
    }
    return light * (0.36 + 0.8 * min(level * 1.4, 1.0)) * smoothstep(0.1, 0.3, across) * smoothstep(end, end - 0.15, across);
}

// From night to warm white sunlight. Many close steps, so no single color forms a stripe.
vec3 dawn(float height) {
    vec3 sky = mix(vec3(0.05, 0.06, 0.19), vec3(0.2, 0.17, 0.44), smoothstep(0.0, 0.24, height));
    sky = mix(sky, vec3(0.5, 0.38, 0.68), smoothstep(0.14, 0.42, height));
    sky = mix(sky, vec3(0.86, 0.62, 0.74), smoothstep(0.3, 0.58, height));
    sky = mix(sky, vec3(1.0, 0.82, 0.68), smoothstep(0.46, 0.72, height));
    sky = mix(sky, vec3(1.0, 0.925, 0.68), smoothstep(0.6, 0.86, height));
    return mix(sky, vec3(1.0, 0.98, 0.87), smoothstep(0.76, 1.05, height));
}

vec4 main(vec2 point) {
    float across = point.x / size.x;
    vec2 place = vec2(point.x, point.y - size.y / 2.0) / unit;
    float voice = pulse < 0.0 ? dot(levels, vec3(0.45, 0.35, 0.2)) : 0.35 + 0.35 * swell(across, 0.0);

    // The river: clouds of dust along a winding course, split by darker lanes.
    float course = 5.0 * sin(across * 4.2 + time * 0.12) + 2.5 * sin(across * 9.0 - time * 0.17);
    float offset = place.y - course;
    float drift = place.x - time * 3.0 - 2.0 * flows.x;
    vec2 flowing = vec2(drift, offset * 1.5) / 34.0;
    vec2 bend = vec2(noise(flowing * 1.3 + 5.0), noise(flowing * 1.3 + 41.0)) - 0.5;
    float dust = cloud(flowing + 1.3 * bend);
    float lane = cloud(flowing * vec2(1.2, 2.2) + 2.0 * bend + 120.0);
    float width = 21.0 + 13.0 * voice;
    float bank = exp(-offset * offset / (width * width));
    float hue = 0.5 + 0.3 * sin(across * 7.5 - time * 0.22) + 0.5 * (noise(flowing * 1.1 + 200.0) - 0.5) + 0.35 * (dust - 0.5);
    vec3 color = mix(mix(vowelFrom, bodyFrom, smoothstep(0.2, 0.5, hue)), bodyTo, smoothstep(0.45, 0.8, hue));
    color = mix(color, consonantTo, smoothstep(0.32, 0.02, hue) * 0.75);
    vec3 light = pigment(color) * bank * smoothstep(0.22, 0.8, dust) * (1.0 - 0.6 * smoothstep(0.5, 0.75, lane) * bank)
        * (1.05 + 0.85 * voice);

    // Wispy strands: bright where the noise crosses its middle, so they curl along the edges of the clouds.
    vec2 curl = flowing * 1.5 + 1.9 * bend;
    float strand = 1.0 - abs(2.0 * noise(curl + 310.0) - 1.0);
    float fine = 1.0 - abs(2.0 * noise(vec2(0.8 * curl.x - 0.6 * curl.y, 0.6 * curl.x + 0.8 * curl.y) * 2.3 + 350.0) - 1.0);
    float wisp = pow(strand, 3.0) * (0.35 + 0.65 * fine);
    float reach = exp(-offset * offset / (2.6 * width * width));
    vec3 tone = mix(mix(consonantTo, bodyFrom, smoothstep(0.25, 0.5, hue)),
        mix(bodyTo, vec3(1.0, 0.7, 0.4), 0.5), smoothstep(0.5, 0.85, hue));
    light += pigment(tone) * wisp * reach * smoothstep(0.15, 0.6, dust) * 0.95 * mix(0.6, 0.85, dark) * (0.6 + 0.7 * voice);

    // Powder: a fine shimmer too small to read as stars, thickest inside the river.
    vec2 grain = vec2(drift, place.y);
    vec2 square = floor(grain / 2.9);
    float mote = mod(square.x, 127.0) + square.y * 131.0 + 700.0;
    vec2 apart = grain - (square + 0.12 + 0.76 * vec2(random(mote + 1.0), random(mote + 2.0))) * 2.9;
    float powder = exp(-dot(apart, apart) / 0.16) * pow(random(mote + 3.0), 2.5)
        * (0.25 + 0.75 * smoothstep(0.25, 0.75, noise(grain * 0.11 + 580.0)));
    light += pigment(mix(tone, mix(vec3(0.6, 0.4, 0.8), vec3(1.0, 0.92, 0.88), dark), 0.55))
        * powder * reach * smoothstep(0.2, 0.65, dust) * 1.3 * mix(0.35, 1.25, dark);

    // A bright core along the middle, and a faint haze everywhere.
    light += pigment(mix(bodyTo, vec3(1.0, 0.85, 0.75), 0.5)) * exp(-offset * offset / (0.12 * width * width))
        * smoothstep(0.4, 0.85, dust) * (0.2 + 0.45 * voice);
    light += pigment(mix(vowelFrom, bodyFrom, across)) * 0.22 * (0.4 + dust);

    vec2 cell = floor(place / 13.0);
    float seed = cell.x + cell.y * 57.0 + 300.0;
    vec2 star = (cell + 0.2 + 0.6 * vec2(random(seed + 11.0), random(seed + 12.0))) * 13.0;
    light += pigment(vec3(0.85, 0.88, 1.0)) * step(0.6, random(seed + 14.0)) * (0.4 + 0.25 * sin(time * 0.8 + seed))
        * stroke(length(place - star), 0.4);

    // Keep the controls at both ends readable.
    light *= 1.0 - 0.72 * smoothstep(0.2, 0.09, across) - 0.72 * smoothstep(end - 0.1, end + 0.02, across);

    // One ribbon per voice band. The fourth follows the whole voice: slow and wide, it drifts against the others and weaves through them.
    float weave = place.y - 0.6 * course;
    float whole = min(1.0, dot(levels, vec3(0.45, 0.45, 0.3)));
    vec3 ribbons = ribbon(weave, across, 0.0, levels.x, flows.x, 1.7, bodyFrom, bodyTo)
        + ribbon(weave, across, 1.0, levels.y, flows.y, 2.7, vowelFrom, vowelTo)
        + ribbon(weave, across, 2.0, levels.z * 0.85, flows.z, 4.4, consonantFrom, consonantTo)
        + 1.1 * ribbon(weave / 1.22, across, 3.0, whole, -0.45 * (flows.x + flows.y), 1.25, wholeFrom, wholeTo);
    // Where soft ribbons cross, all three channels fill up and turn white or gray. Taking out part of the shared amount keeps the color.
    ribbons -= mix(0.55, 0.32, dark) * min(ribbons.r, min(ribbons.g, ribbons.b));
    float peak = max(ribbons.r, max(ribbons.g, ribbons.b));
    ribbons *= mix(1.7, 2.5, dark) * (1.0 - exp(-peak / mix(1.35, 1.75, dark))) / max(peak, 0.001);
    // The clouds dim behind the ribbons, so each ribbon keeps its own color.
    light *= 0.2 + 0.8 * exp(-2.2 * max(ribbons.r, max(ribbons.g, ribbons.b)));

    if (dark > 0.5) {
        vec3 glow = 1.0 - exp(-ribbons - light);
        return vec4(glow, max(glow.r, max(glow.g, glow.b)));
    }

    // One source of sunlight fades into night over a long distance. The clouds bend the fade.
    vec3 sky = dawn((across - 0.05) * 1.32 + place.y * 0.0045 + 0.3 * (dust - 0.5) + 0.22 * bend.x + 0.08 * voice);
    vec2 night = place + vec2(time * 0.8, 0.0) + 400.0;
    vec2 tile = floor(night / 11.0);
    float speck = mod(tile.x, 89.0) + tile.y * 97.0;
    vec2 away = night - (tile + 0.25 + 0.5 * vec2(random(speck + 21.0), random(speck + 22.0))) * 11.0;
    vec3 stars = vec3(1.0, 0.95, 0.9) * step(random(speck + 23.0), 0.2) * (0.65 + 0.35 * sin(time * 0.9 + speck))
        * (stroke(length(away), 0.42) + 0.35 * exp(-dot(away, away) / 1.4));

    // The ribbons and dust tint the light where the sky is bright and give off their own light where it is dark.
    ribbons -= 0.6 * min(ribbons.r, min(ribbons.g, ribbons.b));
    vec3 emitted = 1.7 * (max(ribbons.r, max(ribbons.g, ribbons.b)) + min(ribbons.r, min(ribbons.g, ribbons.b)) - ribbons)
        + 0.6 * (max(light.r, max(light.g, light.b)) + min(light.r, min(light.g, light.b)) - light)
        + vec3(0.45, 0.414, 0.495) * powder + 1.2 * stars;
    vec3 glowing = 1.0 - (1.0 - sky) * exp(-emitted);
    vec3 tinted = sky * exp(-0.75 * ribbons - light * vec3(0.03, 0.15, 0.3));
    return vec4(mix(glowing, tinted, smoothstep(0.5, 0.9, dot(sky, vec3(0.3, 0.59, 0.11)))), 1.0);
}
"""
