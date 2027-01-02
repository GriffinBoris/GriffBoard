package com.griffinboris.griffboard.voice

/**
 * Draws the whole recording capsule in one GPU pass: four ribbons of stardust in front of a dark galaxy.
 * Left to right is time. The ribbons rest almost flat, and talking swells them into tall, fast waves. Each word brightens
 * them in the color of its sound, throws dust off them and lights up the galaxy behind it. While Whisper writes, the
 * ribbons wait dim and light up as far as the text has come. The galaxy fades to plain white or plain dark in a circle
 * around each button.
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
// The voice along the ribbons, 256 values wide. Row 0 holds the low voice, vowels and consonants of each word, row 1 the
// pitch, and row 2 the same three parts for each phrase.
uniform shader trail;
// 1 while Whisper works, how far its text has come along the ribbons, and a glint that passes over the rest.
uniform float working;
uniform float written;
uniform float pulse;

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

vec3 trailAt(float along, float row) {
    float column = clamp(along, 0.0, 1.0) * 255.0;
    float left = floor(column);
    return mix(trail.eval(vec2(left + 0.5, row + 0.5)).rgb, trail.eval(vec2(min(left + 1.0, 255.0) + 0.5, row + 0.5)).rgb, column - left);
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
    // The river: clouds of dust along a winding course, split by dark lanes.
    float course = 5.0 * sin(across * 4.2 + time * 0.12) + 2.5 * sin(across * 9.0 - time * 0.17);
    float offset = place.y - course;
    float drift = place.x + time * 3.0;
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
    vec2 night = place + vec2(time * 0.8, 0.0) + 400.0;
    vec2 tile = floor(night / 11.0);
    float speck = mod(tile.x, 89.0) + tile.y * 97.0;
    vec2 away = night - (tile + 0.25 + 0.5 * vec2(random(speck + 21.0), random(speck + 22.0))) * 11.0;
    vec3 sparks = vec3(0.9, 0.92, 1.0) * step(random(speck + 23.0), 0.3) * (0.55 + 0.3 * sin(time * 0.9 + speck))
        * (stroke(length(away), 0.4) + 0.3 * exp(-dot(away, away) / 1.3));

    // Four ribbons: low voice, vowels, consonants and the whole voice. Each is four strands that twist around each other.
    vec3 word = trailAt(along, 0.0);
    vec3 phrase = trailAt(along, 2.0);
    // The kind of sound sets the color: its strongest part shines, and the others step back.
    vec3 share = word / max(max(word.r, max(word.g, word.b)), 0.15);
    vec3 loud = mix(word, phrase, mix(0.45, 0.85, working));
    // Height needs smoother numbers than color: a wave that follows every syllable has jagged peaks.
    vec3 swell = mix(word, phrase, mix(0.85, 1.0, working));
    float ends = smoothstep(-0.1, 0.16, along) * (1.0 - smoothstep(0.84, 1.08, along));
    float taper = smoothstep(-0.1, 0.2, along) * (1.0 - smoothstep(0.76, 1.1, along));
    float middle = place.y - 13.5 * (0.5 - trailAt(along, 1.0).r) - 0.5 * course;
    // Ribbon dust: smoke and fine grains in the color of the ribbon beside them, carried along with it.
    vec2 stream = vec2(place.x + time * 9.0, middle * 1.5) / 24.0;
    vec2 swirl = vec2(noise(stream * 1.4 + 450.0), noise(stream * 1.4 + 490.0)) - 0.5;
    float smoke = cloud(stream + 1.6 * swirl + 530.0);
    vec2 wind = stream * 1.7 + 2.4 * swirl + 610.0;
    float veins = 1.0 - abs(2.0 * noise(wind) - 1.0);
    float threads = 1.0 - abs(2.0 * noise(vec2(0.8 * wind.x - 0.6 * wind.y, 0.6 * wind.x + 0.8 * wind.y) * 2.3 + 60.0) - 1.0);
    // Each word throws dust off the ribbons. The cloud curls, spreads and thins out while it drifts to the left.
    float blown = along + 0.17 * swirl.x + 0.1 * (threads - 0.5);
    // The smoke gives the dust ragged ends.
    float ragged = along + 0.5 * (smoke - 0.5) + 0.35 * swirl.y;
    vec3 thrown = mix(trailAt(blown, 0.0), trailAt(blown, 2.0), 0.5) * (1.0 - 0.9 * smoothstep(0.8, 1.08, ragged));
    float stir = smoothstep(0.1, 0.9, 1.25 * dot(thrown, vec3(0.5, 0.45, 0.35)));
    float age = (1.0 - clamp(along, 0.0, 1.0)) * (1.0 - working);
    float grains = 0.0;
    for (int layer = 0; layer < 3; layer++) {
        float cellSize = layer == 0 ? 1.5 : layer == 1 ? 2.9 : 0.9;
        vec2 speckle = vec2(place.x + time * (layer == 0 ? 8.0 : layer == 1 ? 11.0 : 6.0), place.y) + 300.0 * float(layer);
        // Leaning the finest layer hides its rows.
        if (layer == 2) speckle = vec2(0.86 * speckle.x - 0.5 * speckle.y, 0.5 * speckle.x + 0.86 * speckle.y);
        vec2 box = floor(speckle / cellSize);
        float id = mod(box.x, 113.0) + box.y * 127.0 + 900.0 + 71.0 * float(layer);
        vec2 off = speckle - (box + 0.15 + 0.7 * vec2(random(id + 1.0), random(id + 2.0))) * cellSize;
        float weight = random(id + 3.0);
        grains += exp(-dot(off, off) / (layer == 0 ? 0.07 : layer == 1 ? 0.11 : 0.05))
            * weight * weight * (layer == 2 ? 2.8 * stir * weight : 1.0);
    }
    float sand = mix(1.0, 0.55 + 1.5 * grains, stir);
    vec3 ribbons = vec3(0.0);
    vec3 shed = vec3(0.0);
    for (int index = 0; index < 4; index++) {
        float band = float(index);
        vec3 part = index == 0 ? vec3(1.0, 0.0, 0.0) : index == 1 ? vec3(0.0, 1.0, 0.0) : index == 2 ? vec3(0.0, 0.0, 1.0) : vec3(0.45, 0.45, 0.25);
        float waves = index == 0 ? 1.2 : index == 1 ? 1.75 : index == 2 ? 2.3 : 0.9;
        vec3 first = index == 0 ? BODY_FROM : index == 1 ? VOWEL_FROM : index == 2 ? CONSONANT_FROM : WHOLE_FROM;
        vec3 second = index == 0 ? BODY_TO : index == 1 ? VOWEL_TO : index == 2 ? CONSONANT_TO : WHOLE_TO;
        float shine = index == 3 ? 0.8 : dot(share, part);
        // The ribbons rest almost flat. Words swell them, and even a soft voice lifts them most of the way.
        float lift = 1.0 - exp(-2.6 * dot(swell, part));
        float height = (3.0 + 22.0 * lift) * (0.74 + 0.46 * voice) * taper;
        float strength = (0.5 + 0.8 * min(dot(loud, part), 1.0) * (0.45 + 0.55 * shine * shine)) * (0.9 + 0.3 * voice) * (1.0 + 0.5 * lift);
        float nearest = 99.0;
        vec3 tint = vec3(0.0);
        for (int strand = 0; strand < 4; strand++) {
            float spread = (float(strand) - 1.5) / 1.5;
            float phase = TURN * waves * along + time * waves * (1.5 + 0.25 * band) + band * 2.1 + spread * mix(0.95, 0.42, lift);
            float gap = middle - height * sin(phase) * (1.0 - 0.25 * spread * spread);
            // Measured across the ribbon instead of straight up, so that steep waves stay as thin as flat ones.
            float slope = height * cos(phase) * TURN * waves / (to - from);
            gap /= sqrt(1.0 + 0.3 * slope * slope);
            vec3 color = mix(first, second, 0.5 + 0.5 * sin(along * 5.5 + spread + time * 0.3 + band));
            float glow = 0.045 * exp(-abs(gap) / 9.0);
            if (abs(gap) < 14.0) {
                // Dust runs along each strand in long streaks, so the ribbon looks spun instead of painted.
                float streak = noise(vec2(place.x * 0.1 + time * 2.5 + band * 31.0 + 9.0 * spread, gap * 0.55 + 90.0 + 13.0 * band));
                float fleck = noise(vec2(place.x * 0.42 + time * 9.0 + band * 47.0, gap * 1.5 + 190.0 + 17.0 * band));
                glow += (0.35 + 0.85 * streak + 0.75 * fleck * fleck) * (0.34 * exp(-gap * gap / 3.0) + 0.15 * sand * exp(-gap * gap / 24.0));
            }
            ribbons += color * strength * ends * glow;
            nearest = min(nearest, abs(gap));
            tint += 0.25 * color;
        }
        // What the ribbon sheds: dense beside it, thinning out over the background.
        float given = 0.5 + 1.9 * min(dot(thrown, part), 1.0);
        shed += tint * given * (0.75 * exp(-nearest / 5.0) + 0.45 * exp(-nearest / (12.0 + 34.0 * stir * (0.4 + 1.2 * age))));
    }
    // Where soft ribbons cross, all three channels fill up and turn white or gray. Taking out part of the shared amount keeps the color.
    ribbons -= 0.5 * min(ribbons.r, min(ribbons.g, ribbons.b));
    shed -= mix(0.45, 0.85, stir) * min(shed.r, min(shed.g, shed.b));
    float peak = max(ribbons.r, max(ribbons.g, ribbons.b));
    ribbons *= 2.7 * (1.0 - exp(-peak / 1.25)) / max(peak, 0.001);

    // None of the dust settles around the buttons, and little behind the timer.
    float loose = smoothstep(-0.3, 0.3, ragged) * (1.0 - 0.88 * smoothstep(0.7, 1.15, ragged))
        * mix(1.0, smoothstep(20.0, 48.0, length(place - vec2(28.0, 0.0))), buttons.x)
        * mix(1.0, smoothstep(24.0, 52.0, length(place - vec2(size.x / unit - 28.0, 0.0))), buttons.y);
    vec3 dusty = shed * loose * ((0.56 + 2.2 * stir) * smoothstep(0.35, 0.85, smoke)
        * (1.0 - 0.75 * stir * smoothstep(0.35, 0.75, lane)) * mix(1.0, 0.25 + 1.1 * threads * threads, stir)
        + (0.7 + 3.4 * stir * threads) * veins * veins * veins * smoothstep(0.25, 0.65, smoke)
        + 2.6 * grains * (0.2 + 1.3 * smoothstep(0.3, 0.75, smoke)));
    // However loud the voice, the dust keeps its color and stays behind the ribbons.
    float thick = max(dusty.r, max(dusty.g, dusty.b));
    dusty *= 2.0 * (1.0 - exp(-thick / 2.0)) / max(thick, 0.001);

    // Whisper has written the words up to here. The rest waits, dim and cool, with a glint passing over it.
    float waiting = working * smoothstep(-0.17, 0.17, ragged + 0.35 - 1.7 * written);
    float glint = fract(along - pulse + 0.5) - 0.5;
    float gray = dot(ribbons, vec3(0.35, 0.4, 0.25)) * (1.0 + 1.3 * exp(-glint * glint / 0.012));
    ribbons = mix(ribbons, gray * vec3(0.17, 0.2, 0.36), waiting);
    dusty = mix(dusty, dot(dusty, vec3(0.33)) * vec3(0.2, 0.22, 0.36), waiting);
    // The clouds and dust dim behind the ribbons, so each ribbon keeps its own color.
    float front = max(ribbons.r, max(ribbons.g, ribbons.b));
    light *= (0.5 + 1.8 * stir * threads * threads) * (1.0 - 0.6 * waiting) * (0.2 + 0.8 * exp(-1.8 * front));
    ribbons += dusty * (0.25 + 0.75 * exp(-1.6 * front));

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
