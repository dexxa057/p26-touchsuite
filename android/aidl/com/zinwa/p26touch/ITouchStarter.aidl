package com.zinwa.p26touch;

// No arbitrary filenames, commands, arguments or input data cross this interface.
interface ITouchStarter {
    int startTouch() = 0;
    oneway void destroy() = 16777114;
}
