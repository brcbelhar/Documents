package com.nikhil.documents

import android.app.Application
import android.net.Uri
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PdfViewerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val application = mockk<Application>(relaxed = true)
    private lateinit var viewModel: PdfViewerViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        viewModel = PdfViewerViewModel(application)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createMockUri(pathStr: String): Uri {
        val mockUri = mockk<Uri>(relaxed = true)
        every { mockUri.scheme } returns "file"
        every { mockUri.path } returns pathStr
        every { mockUri.toString() } returns "file://$pathStr"
        return mockUri
    }

    @Test
    fun `setFiles initializes state with correct initial file`() {
        val mockUri1 = createMockUri("/path/to/doc1.pdf")
        val mockUri2 = createMockUri("/path/to/doc2.pdf")

        viewModel.setFiles(listOf(mockUri1, mockUri2), 1)

        val state = viewModel.uiState.value
        assertTrue(state is PdfViewerUiState.Success)
        val successState = state as PdfViewerUiState.Success
        assertEquals(2, successState.files.size)
        assertEquals(1, successState.currentFileIndex)
        assertEquals(0, successState.currentPageIndex)
    }

    @Test
    fun `onPageChanged updates page and stores total pages keyed by Uri`() {
        val mockUri = createMockUri("/path/to/doc1.pdf")

        viewModel.setFiles(listOf(mockUri), 0)
        viewModel.onPageChanged(0, 2, 10)

        val state = viewModel.uiState.value as PdfViewerUiState.Success
        assertEquals(2, state.currentPageIndex)
        assertEquals(10, state.totalPages)
    }

    @Test
    fun `onFileChanged updates file index and retrieves cached total pages`() {
        val mockUri1 = createMockUri("/path/to/doc1.pdf")
        val mockUri2 = createMockUri("/path/to/doc2.pdf")

        viewModel.setFiles(listOf(mockUri1, mockUri2), 0)
        viewModel.onPageChanged(1, 0, 15) // cache page count for file 1

        viewModel.onFileChanged(1)

        val state = viewModel.uiState.value as PdfViewerUiState.Success
        assertEquals(1, state.currentFileIndex)
        assertEquals(0, state.currentPageIndex)
        assertEquals(15, state.totalPages)
    }
}
