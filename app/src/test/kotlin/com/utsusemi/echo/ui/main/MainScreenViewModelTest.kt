package com.utsusemi.echo.ui.main

import com.utsusemi.echo.data.DataRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainScreenViewModelTest {

  private val dispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun uiState_startsAsLoading() = runTest(dispatcher) {
    val viewModel = MainScreenViewModel(FakeDataRepository(flowOf(listOf("Sample"))))

    assertEquals(MainScreenUiState.Loading, viewModel.uiState.value)
  }

  @Test
  fun uiState_emitsSuccessWithRepositoryData() = runTest(dispatcher) {
    val viewModel = MainScreenViewModel(FakeDataRepository(flowOf(listOf("Alpha", "Beta"))))
    val states = mutableListOf<MainScreenUiState>()

    val collector = launch { viewModel.uiState.toList(states) }
    advanceUntilIdle()

    assertTrue(
      states.any { it is MainScreenUiState.Success && it.data == listOf("Alpha", "Beta") },
    )
    collector.cancel()
  }

  @Test
  fun uiState_emitsErrorWhenRepositoryFails() = runTest(dispatcher) {
    val failure = RuntimeException("boom")
    val viewModel = MainScreenViewModel(FakeDataRepository(flow { throw failure }))
    val states = mutableListOf<MainScreenUiState>()

    val collector = launch { viewModel.uiState.toList(states) }
    advanceUntilIdle()

    val error = states.filterIsInstance<MainScreenUiState.Error>().singleOrNull()
    assertEquals(1, states.count { it is MainScreenUiState.Error })
    assertSame(failure, error?.throwable)
    collector.cancel()
  }
}

private class FakeDataRepository(
  override val data: Flow<List<String>>,
) : DataRepository
