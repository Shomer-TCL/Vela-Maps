package app.vela.core.search

import app.vela.core.model.LatLng
import app.vela.core.model.Place
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteIntentResolverTest {
    private val near = LatLng(40.0, -73.0)
    private val a = Place("a", "A", LatLng(41.0, -73.0))
    private val b = Place("b", "B", LatLng(41.1, -73.0))

    @Test fun wholeNameDoesNotBecomeTrip() = runBlocking {
        val calls = mutableListOf<String>()
        val road = Place("road", "Road to Hana", near)
        val result = RouteIntentResolver.resolve("Road", "Hana", near, near) { q, _, _ ->
            calls += q
            listOf(road)
        }
        assertEquals(RouteIntentResolver.Result.PlainResults("Road to Hana", listOf(road)), result)
        assertEquals(listOf("Road to Hana"), calls)
    }

    @Test fun missingOriginDoesNotSearchOrRouteFromGps() = runBlocking {
        val calls = mutableListOf<String>()
        val result = RouteIntentResolver.resolve("A", "B", near, near) { q, _, _ ->
            calls += q
            emptyList()
        }
        assertEquals(RouteIntentResolver.Result.Missing("A"), result)
        assertEquals(listOf("A to B", "A"), calls)
    }

    @Test fun destinationRankedAroundExactOriginAndNotPhone() = runBlocking {
        val result = RouteIntentResolver.resolve("A", "B", near, near) { q, at, rank ->
            when (q) {
                "A" -> listOf(Place("shop", "A Shop", near, rating = 5.0), a)
                "B" -> {
                    assertEquals(a.location, at)
                    assertEquals(a.location, rank)
                    listOf(Place("far", "B", LatLng(20.0, -73.0)), b)
                }
                else -> emptyList()
            }
        }
        assertEquals(RouteIntentResolver.Result.Trip(a, b), result)
    }

    @Test fun missingDestinationDoesNotOpenPartialTrip() = runBlocking {
        val result = RouteIntentResolver.resolve("A", "B", near, near) { q, _, _ ->
            if (q == "A") listOf(a) else emptyList()
        }
        assertEquals(RouteIntentResolver.Result.Missing("B"), result)
    }

    @Test fun canceledProviderReturningAResultCannotPublishTrip() = runBlocking {
        val calls = mutableListOf<String>()
        var returned = false
        val request = launch {
            RouteIntentResolver.resolve("A", "B", near, near) { q, _, _ ->
                calls += q
                if (q == "A") {
                    currentCoroutineContext().cancel()
                    // Deliberately simulate a provider that ignores the cancellation.
                    listOf(a)
                } else emptyList()
            }
            returned = true
        }
        request.join()
        assertTrue(request.isCancelled)
        assertEquals(false, returned)
        assertEquals(listOf("A to B", "A"), calls)
    }

    @Test fun providerCancellationIsNotANormalMissingResult() = runBlocking {
        var canceled = false
        try {
            RouteIntentResolver.resolve("A", "B", near, near) { _, _, _ ->
                throw CancellationException("superseded")
            }
        } catch (_: CancellationException) {
            canceled = true
        }
        assertTrue(canceled)
    }
}
