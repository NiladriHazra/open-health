package dev.watchtracker.ui.workout

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.R
import dev.watchtracker.domain.workout.Exercise
import dev.watchtracker.ui.components.hairline

/** Exercise thumbnail: a dumbbell on a white rounded tile with a hairline. */
@Composable
fun ExerciseThumb(ex: Exercise?, size: Dp = 46.dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size * 0.26f)
    Box(modifier.size(size).clip(shape).background(Color.White).hairline(shape, strength = 0.6f), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.ic_exercise), ex?.name, Modifier.padding(size * 0.06f), contentScale = ContentScale.Fit)
    }
}
