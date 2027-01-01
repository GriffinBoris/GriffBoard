package com.griffinboris.griffboard.voice

/** Most stars that [RIBBON_SHADER] draws at once. */
internal const val STAR_COUNT = 24

/**
 * Draws the whole recording capsule in one GPU pass: a record of the voice in front of a dark galaxy.
 * Left to right is time and height is pitch. Four soft ribbons share one line while the speaker pauses, and each opens as
 * wide as its part of the voice was loud. Each beat of the voice leaves a star. While Whisper writes, the record waits dim
 * and lights up as far as the text has come. The galaxy fades to plain white or plain dark in a circle around each button.
 * It needs the functions in [cloudShader].
 */
internal const val RIBBON_SHADER = """
uniform vec2 size;
// Pixels per design dp. The picture was designed 56 dp high and scales with the height.
uniform float unit;
uniform float dark;
uniform float time;
// Loudness of the voice right now.
uniform float voice;
// Where the ribbons end, from 0 to 1 across the capsule. The controls sit to the right of it.
uniform float end;
// How much room the buttons at the left and right need, from 0 to 1.
uniform vec2 buttons;
// The voice along the ribbons, 256 values wide. Row 0 holds the low voice, vowels and consonants, and row 1 the pitch.
uniform shader trail;
// Turns of the ribbons around each other at their left end.
uniform float twist;
// Where the voice is now, from 0 to 1 along the ribbons, and the brightness of the point there.
uniform float head;
uniform float tip;
// 1 while Whisper works, how far its text has come along the ribbons, and a glint that passes over the rest.
uniform float working;
uniform float written;
uniform float pulse;
// For each star: place along the ribbons, pitch, loudness and brightness.
uniform vec4 stars[$STAR_COUNT];

const float TURN = 6.2831853;
const vec3 BODY_FROM = vec3(0.48, 0.24, 1.0);
const vec3 BODY_TO = vec3(1.0, 0.37, 0.77);
const vec3 VOWEL_FROM = vec3(0.18, 0.48, 1.0);
const vec3 VOWEL_TO = vec3(0.49, 0.42, 1.0);
const vec3 CONSONANT_FROM = vec3(0.1, 0.88, 0.69);
const vec3 CONSONANT_TO = vec3(0.25, 0.77, 1.0);
const vec3 WHOLE_FROM = vec3(1.0, 0.56, 0.12);
const vec3 WHOLE_TO = vec3(1.0, 0.78, 0.3);

float stroke(float distance, float width) {
    return 1.0 - smoothstep(width - 0.5 / unit, width + 0.5 / unit, distance);
}

vec4 record(float column) {
    return vec4(trail.eval(vec2(column + 0.5, 0.5)).rgb, trail.eval(vec2(column + 0.5, 1.5)).r);
}

// The low voice, vowels, consonants and pitch at one place along the ribbons, all from 0 to 1.
vec4 heardAt(float along) {
    float column = clamp(along, 0.0, 1.0) * 255.0;
    float left = floor(column);
    return mix(record(left), record(min(left + 1.0, 255.0)), column - left);
}

// Distance in dp from the middle of the capsule. Higher pitch sits higher up.
float heightOf(float pitch) { return (0.5 - pitch) * 30.0; }

vec3 glow(float distance, vec3 color) {
    return color * (0.23 * exp(-distance * distance / 4.0) + 0.15 * exp(-distance * distance / 22.0) + 0.075 * exp(-abs(distance) / 9.0));
}

// Distance from the white or dark circle around a button. The galaxy reaches around its near side and thins out behind it.
float around(vec2 button, float radius) {
    float behind = min(button.x, 0.0);
    return length(button) - behind * behind / 28.0 - radius;
}

vec4 main(vec2 point) {
    float across = point.x / size.x;
    vec2 place = vec2(point.x, point.y - size.y / 2.0) / unit;
    float from = mix(10.0, 53.0, buttons.x);
    float to = end * size.x / unit - 4.0;
    float along = (place.x - from) / max(to - from, 1.0);
    vec4 heard = heardAt(along);
    // The ribbons round off at the newest word, like the tip of a brush.
    float tipward = clamp((head - along) / 0.07, 0.0, 1.0);
    heard.rgb *= sqrt(tipward * (2.0 - tipward));
    // The kind of sound sets the color: its strongest part shines, and the others step back.
    vec3 share = heard.rgb / max(max(heard.r, max(heard.g, heard.b)), 0.15);
    vec3 shine = heard.rgb * share * share;

    // The river: clouds of dust along a winding course, split by dark lanes.
    float course = 5.0 * sin(across * 4.2 + time * 0.12) + 2.5 * sin(across * 9.0 - time * 0.17);
    float offset = place.y - course;
    float drift = place.x - time * 3.0;
    vec2 flowing = vec2(drift, offset * 1.5) / 34.0;
    vec2 bend = vec2(noise(flowing * 1.3 + 5.0), noise(flowing * 1.3 + 41.0)) - 0.5;
    float dust = cloud(flowing + 1.3 * bend);
    float lane = cloud(flowing * vec2(1.2, 2.2) + 2.0 * bend + 120.0);
    float width = 17.0 + 13.0 * voice;
    float bank = exp(-offset * offset / (width * width));
    float hue = 0.5 + 0.3 * sin(across * 7.5 - time * 0.22) + 0.5 * (noise(flowing * 1.1 + 200.0) - 0.5) + 0.35 * (dust - 0.5);
    vec3 color = mix(mix(VOWEL_FROM, BODY_FROM, smoothstep(0.2, 0.5, hue)), BODY_TO, smoothstep(0.45, 0.8, hue));
    color = mix(color, CONSONANT_TO, smoothstep(0.32, 0.02, hue) * 0.75);
    vec3 light = color * bank * smoothstep(0.34, 0.86, dust) * (1.0 - 0.8 * smoothstep(0.45, 0.7, lane) * bank)
        * (0.95 + 0.85 * voice);

    // Wispy strands: bright where the noise crosses its middle, so they curl along the edges of the clouds.
    vec2 curl = flowing * 1.5 + 1.9 * bend;
    float strand = 1.0 - abs(2.0 * noise(curl + 310.0) - 1.0);
    float fine = 1.0 - abs(2.0 * noise(vec2(0.8 * curl.x - 0.6 * curl.y, 0.6 * curl.x + 0.8 * curl.y) * 2.3 + 350.0) - 1.0);
    float wisp = pow(strand, 3.0) * (0.35 + 0.65 * fine);
    float reach = exp(-offset * offset / (2.6 * width * width));
    vec3 tone = mix(mix(CONSONANT_TO, BODY_FROM, smoothstep(0.25, 0.5, hue)),
        mix(BODY_TO, vec3(1.0, 0.7, 0.4), 0.5), smoothstep(0.5, 0.85, hue));
    light += tone * wisp * reach * smoothstep(0.2, 0.65, dust) * 0.7 * (0.6 + 0.7 * voice);

    // Powder: a fine shimmer too small to read as stars, thickest inside the river.
    vec2 grain = vec2(drift, place.y);
    vec2 square = floor(grain / 2.9);
    float mote = mod(square.x, 127.0) + square.y * 131.0 + 700.0;
    vec2 apart = grain - (square + 0.12 + 0.76 * vec2(random(mote + 1.0), random(mote + 2.0))) * 2.9;
    float powder = exp(-dot(apart, apart) / 0.16) * pow(random(mote + 3.0), 2.5)
        * (0.25 + 0.75 * smoothstep(0.25, 0.75, noise(grain * 0.11 + 580.0)));
    light += mix(tone, vec3(1.0, 0.92, 0.88), 0.55) * powder * reach * smoothstep(0.2, 0.65, dust) * 1.6;

    // A bright core along the middle.
    light += mix(BODY_TO, vec3(1.0, 0.85, 0.75), 0.5) * exp(-offset * offset / (0.12 * width * width))
        * smoothstep(0.45, 0.85, dust) * (0.2 + 0.45 * voice);

    // A few quiet stars, each with a faint halo.
    vec2 night = place + vec2(-time * 0.8, 0.0) + 400.0;
    vec2 tile = floor(night / 11.0);
    float speck = mod(tile.x, 89.0) + tile.y * 97.0;
    vec2 away = night - (tile + 0.25 + 0.5 * vec2(random(speck + 21.0), random(speck + 22.0))) * 11.0;
    vec3 sparks = vec3(0.9, 0.92, 1.0) * step(random(speck + 23.0), 0.3) * (0.55 + 0.3 * sin(time * 0.9 + speck))
        * (stroke(length(away), 0.4) + 0.3 * exp(-dot(away, away) / 1.3));

    // The ribbons. Low voice, vowels, consonants and the whole voice braid around the height of the pitch.
    vec3 ribbons = vec3(0.0);
    float turns = twist + TURN * 2.2 * along;
    float shift = place.y - heightOf(heard.w);
    float whole = dot(heard.rgb, vec3(0.45, 0.45, 0.2));
    for (int index = 0; index < 4; index++) {
        float side = (float(index) - 1.5) / 1.5;
        float shade = 0.5 + 0.5 * side;
        ribbons += glow(shift - (0.7 + 11.0 * heard.r) * (0.85 * side + 0.3 * sin(turns + side * 0.5)),
            mix(BODY_FROM, BODY_TO, shade)) * (0.2 + 0.75 * shine.r);
        ribbons += glow(shift - (0.7 + 11.0 * heard.g) * (-0.6 * side + 0.35 * sin(turns * 1.27 + 2.3 + side * 0.5)),
            mix(VOWEL_FROM, VOWEL_TO, shade)) * (0.2 + 0.75 * shine.g);
        ribbons += glow(shift - (0.7 + 11.0 * heard.b) * (1.15 * side + 0.25 * sin(turns * 1.6 + 4.4 + side * 0.5)),
            mix(CONSONANT_FROM, CONSONANT_TO, shade)) * (0.06 + 0.9 * shine.b);
        ribbons += glow(shift - (0.6 + 11.0 * whole) * (0.28 * side + 0.55 * sin(turns * 0.8 + 3.6 + side * 0.4)),
            mix(WHOLE_FROM, WHOLE_TO, shade)) * (0.05 + 0.7 * whole);
    }
    ribbons *= 1.05 * smoothstep(-0.02, 0.14, along) * (1.0 - smoothstep(head - 0.05, head + 0.035, along + 0.0003 * shift * shift));
    // Where soft ribbons cross, all three channels fill up and turn white or gray. Taking out part of the shared amount keeps the color.
    ribbons -= 0.52 * min(ribbons.r, min(ribbons.g, ribbons.b));
    float peak = max(ribbons.r, max(ribbons.g, ribbons.b));
    ribbons *= 3.0 * (1.0 - exp(-peak / 1.25)) / max(peak, 0.001);

    // Whisper has written the words up to here. The rest waits, dim and cool, with a glint passing over it.
    float waiting = working * smoothstep(-0.05, 0.05, along + 0.05 - 1.1 * written);
    float glint = fract(along - pulse + 0.5) - 0.5;
    float gray = dot(ribbons, vec3(0.35, 0.4, 0.25)) * (1.0 + 1.3 * exp(-glint * glint / 0.012));
    ribbons = mix(ribbons, gray * vec3(0.17, 0.2, 0.36), waiting);
    light *= 0.7 * (1.0 - 0.6 * waiting);

    // Each beat of the voice leaves a star: as big as it was loud and as high as it was pitched.
    for (int index = 0; index < $STAR_COUNT; index++) {
        vec4 star = stars[index];
        vec2 gap = vec2(place.x - mix(from, to, star.x), place.y - heightOf(star.y));
        if (star.w > 0.0 && abs(gap.x) < 34.0) {
            float far = dot(gap, gap);
            float ray = 2.0 + 3.0 * star.z;
            float rays = exp(-abs(gap.x) * 1.6 - abs(gap.y) / ray) + exp(-abs(gap.y) * 1.6 - abs(gap.x) / ray);
            vec3 halo = mix(mix(VOWEL_FROM, BODY_TO, star.y), vec3(1.0, 0.8, 0.5), smoothstep(0.75, 1.0, star.z));
            ribbons += 0.62 * star.w * (1.0 - 0.85 * working * step(written, star.x))
                * (vec3(1.0, 0.95, 0.98) * (1.7 * exp(-far / (0.9 + 2.0 * star.z)) + 0.5 * rays)
                + halo * (0.8 * exp(-far / (16.0 + 34.0 * star.z)) + 0.3 * max(exp(-sqrt(far) / 8.0) - 0.015, 0.0)));
        }
    }

    // The point where the voice comes in, or where Whisper is writing.
    float now = mix(head, written, working);
    vec2 birth = vec2(place.x - mix(from, to, now), place.y - heightOf(heardAt(now).w));
    ribbons += vec3(1.0, 0.94, 0.98) * tip * (exp(-dot(birth, birth) / 3.5) + 0.3 * exp(-dot(birth, birth) / 26.0));
    // The clouds dim behind the ribbons, so each ribbon keeps its own color.
    light *= 0.2 + 0.8 * exp(-2.2 * max(ribbons.r, max(ribbons.g, ribbons.b)));

    // The galaxy wraps around the buttons. Its clouds soften the edge.
    vec3 space = mix(vec3(0.028, 0.03, 0.085), vec3(0.075, 0.04, 0.15), smoothstep(0.3, 0.7, dust) * reach);
    float inside = min(around(vec2(place.x - 28.0, place.y), 18.0) + 400.0 * (1.0 - buttons.x),
        around(vec2(size.x / unit - 28.0 - place.x, place.y), 23.0) + 90.0 * (1.0 - buttons.y));
    float edge = max(44.0 * (dust - 0.5) + 23.0 * bend.y, -5.0) * smoothstep(-2.0, 20.0, inside);
    float depth = smoothstep(0.0, mix(34.0, 54.0, dark), inside + edge * mix(1.0, 0.7, dark));
    if (dark > 0.5) {
        vec3 galaxy = 1.0 - (1.0 - space) * exp(-light * depth - sparks * (0.35 + 0.65 * depth));
        return vec4(1.0 - (1.0 - mix(vec3(0.045, 0.047, 0.075), galaxy, 0.25 + 0.75 * depth)) * exp(-ribbons), 1.0);
    }
    // On white, it fades through violet and lilac instead of gray.
    vec3 galaxy = 1.0 - (1.0 - space) * exp(-ribbons * smoothstep(0.0, 0.6, depth) - light * (0.35 + 0.65 * depth) - sparks);
    vec3 tint = mix(vec3(0.75, 0.85, 1.45), vec3(0.95, 0.68, 1.3), smoothstep(0.3, 0.7, hue));
    return vec4(1.0 - (1.0 - galaxy) * pow(vec3(depth), 0.75 * tint), 1.0);
}
"""
