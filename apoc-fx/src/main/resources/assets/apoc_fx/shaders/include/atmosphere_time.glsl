// The atmosphere's shaders get the time in seconds wrapped to TIME_PERIOD (AtmosphereRenderer.TIME_PERIOD), which a
// float holds to a fraction of a millisecond however long the game runs. Whatever moves with time moves at a rate
// rounded to a whole number of turns per period, so nothing jumps when the time wraps.

const float TIME_PERIOD = 3600.0;

// A rate in turns a second, rounded to a whole number of turns per period.
float timeTurns(float perSecond) {
    return floor(perSecond * TIME_PERIOD + 0.5) / TIME_PERIOD;
}

// An angular speed in radians a second, rounded likewise.
float timeAngular(float radiansPerSecond) {
    return timeTurns(radiansPerSecond / 6.2831853) * 6.2831853;
}
