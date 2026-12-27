package app.vela.core.search

import app.vela.core.model.LatLng
import app.vela.core.model.Place
import app.vela.core.model.distanceTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/** Typed "A to B" resolves TWO endpoints before anything may request a route. This resolver
 * never publishes UI state, opens a trip, or substitutes the phone's location for a missing A. */
object RouteIntentResolver {
    sealed interface Result {
        data class PlainResults(val query: String, val places: List<Place>) : Result
        data class Missing(val text: String) : Result
        data class Trip(val origin: Place, val destination: Place) : Result
    }

    suspend fun resolve(
        from: String,
        to: String,
        near: LatLng?,
        bias: LatLng?,
        search: suspend (query: String, near: LatLng?, rankFrom: LatLng?) -> List<Place>,
    ): Result {
        suspend fun lookup(query: String, at: LatLng?, rank: LatLng?): List<Place> {
            coroutineContext.ensureActive()
            val hits = try {
                search(query, at, rank)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            // Providers may turn even a coroutine cancellation into an empty/successful list.
            coroutineContext.ensureActive()
            return hits
        }
        val phrase = "$from to $to"
        val whole = lookup(phrase, near, bias)
        if (whole.any { it.name.contains(phrase, ignoreCase = true) }) return Result.PlainResults(phrase, whole)

        val origin = endpoint(from, lookup(from, near, bias), bias ?: near) ?: return Result.Missing(from)
        val destination = endpoint(to, lookup(to, origin.location, origin.location), origin.location) ?: return Result.Missing(to)
        return Result.Trip(origin, destination)
    }

    private fun endpoint(query: String, places: List<Place>, anchor: LatLng?): Place? {
        val exact = places.filter { it.name.equals(query, ignoreCase = true) }
        if (exact.isNotEmpty()) {
            return if (anchor == null) exact.first() else exact.minByOrNull { anchor.distanceTo(it.location) }
        }
        // Prefer an address/locality to a business that merely contains the town's name.
        return places.firstOrNull { it.rating == null && it.category == null } ?: places.firstOrNull()
    }
}
