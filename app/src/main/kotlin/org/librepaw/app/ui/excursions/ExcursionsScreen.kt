package org.librepaw.app.ui.excursions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.librepaw.app.R
import org.librepaw.app.data.pets.Excursion
import org.librepaw.app.data.pets.PetRepository
import org.librepaw.app.ui.common.asString
import org.librepaw.app.ui.common.rememberFormatting
import org.librepaw.app.ui.home.BottomBarClearance

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExcursionsScreen(
  petId: Int,
  petName: String,
  petRepository: PetRepository,
  onBack: () -> Unit,
  onExcursionClick: (Excursion) -> Unit,
  modifier: Modifier = Modifier,
  viewModel: ExcursionsViewModel = viewModel(key = "excursions-$petId") { ExcursionsViewModel(petId, petRepository) },
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  Scaffold(
    modifier = modifier,
    topBar = {
      CenterAlignedTopAppBar(
        title = { Text(stringResource(R.string.excursions_title)) },
        navigationIcon = {
          IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
        },
        actions = {
          IconButton(onClick = viewModel::refresh) { Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.action_refresh)) }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
          ),
      )
    },
  ) { innerPadding ->
    Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
      when (val state = uiState) {
        ExcursionsUiState.Loading ->
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is ExcursionsUiState.Failed ->
          Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Text(stringResource(R.string.excursions_couldnt_load), style = MaterialTheme.typography.titleLarge)
            Text(
              state.message.asString(),
              modifier = Modifier.padding(top = 8.dp),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = viewModel::refresh, modifier = Modifier.padding(top = 24.dp)) { Text(stringResource(R.string.action_try_again)) }
          }
        is ExcursionsUiState.Loaded ->
          if (state.excursions.isEmpty()) {
            Column(
              modifier = Modifier.fillMaxSize().padding(32.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center,
            ) {
              Text(stringResource(R.string.excursions_empty_title), style = MaterialTheme.typography.titleLarge)
              Text(
                stringResource(R.string.excursions_empty_description, petName),
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomBarClearance)) {
              items(state.excursions, key = { it.id }) { excursion ->
                ExcursionRow(excursion = excursion, homeNamesById = state.homeNamesById, onClick = { onExcursionClick(excursion) })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              }
            }
          }
      }
    }
  }
}

@Composable
private fun ExcursionRow(excursion: Excursion, homeNamesById: Map<Int, String>, onClick: () -> Unit) {
  val format = rememberFormatting()
  Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 18.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text(format.dateTime(excursion.startTime), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
      if (excursion.isOngoing) {
        Badge(icon = Icons.Filled.Pets, text = stringResource(R.string.excursions_away_now), color = MaterialTheme.colorScheme.tertiary)
      } else if (excursion.endedWithLostSignal) {
        Badge(icon = Icons.Filled.GpsOff, text = stringResource(R.string.excursions_signal_lost), color = MaterialTheme.colorScheme.onSurfaceVariant)
      } else if (excursion.isLikelyVehicleTrip) {
        Badge(icon = Icons.Filled.DirectionsCar, text = stringResource(R.string.excursions_car_ride), color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }

    routeText(excursion, homeNamesById)?.let { text ->
      Row(modifier = Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
          Icons.Filled.SwapHoriz,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text,
          modifier = Modifier.padding(start = 6.dp),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
      excursion.durationMillis?.let { IconLabel(icon = Icons.Filled.Schedule, text = format.duration(it)) }
      excursion.distanceMeters?.let { IconLabel(icon = Icons.Filled.Map, text = format.distance(it)) }
    }
  }
}

@Composable
private fun Badge(icon: ImageVector, text: String, color: Color) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
    Text(text, modifier = Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, color = color)
  }
}

@Composable
private fun IconLabel(icon: ImageVector, text: String) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    Text(text, modifier = Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

/**
 * `"Home → Cabin"` when both ends resolve to a known home *and* they differ, an ordinary round
 * trip to the same home says nothing new here.
 */
private fun routeText(excursion: Excursion, homeNamesById: Map<Int, String>): String? {
  val start = homeNamesById[excursion.startHomeId] ?: return null
  val end = homeNamesById[excursion.endHomeId] ?: return null
  if (start == end) return null
  return "$start → $end"
}

