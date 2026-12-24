package com.iscan.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.iscan.core.model.Category

private val CARD_MIN_WIDTH = 152.dp
private val CARD_MIN_HEIGHT = 132.dp

/** Large cards to choose a category, or create one. */
@Composable
fun CategoryGrid(
    categories: List<Category>,
    onCategory: (Long) -> Unit,
    onNewCategory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(CARD_MIN_WIDTH),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        // A short list sits at the bottom, within reach of the thumb.
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
    ) {
        items(categories, key = { it.id }) { category ->
            Card(
                onClick = { onCategory(category.id) },
                colors =
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
            ) { CardContent(category.settings.icon.drawable, category.settings.name) }
        }
        item {
            OutlinedCard(onClick = onNewCategory) {
                CardContent(R.drawable.ui_add, stringResource(R.string.ui_new_category))
            }
        }
    }
}

@Composable
private fun CardContent(
    icon: Int,
    text: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = CARD_MIN_HEIGHT).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(40.dp))
        Text(text, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
    }
}
