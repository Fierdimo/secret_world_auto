package com.secretworld.auto.feature.discover

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.ui.Modifier

/**
 * Una fila de lista que se desliza a su sitio al reordenarse, salvo [still]:
 * conduciendo, salta. Ver `Motion.reduced`.
 */
internal fun LazyItemScope.reorderable(still: Boolean): Modifier = if (still) Modifier else Modifier.animateItem()
