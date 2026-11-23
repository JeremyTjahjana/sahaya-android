package id.sahaya.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.model.PhotoMetadata
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlacesMappingTest {
    @Test fun missingFieldsNeverInventAPlaceOrPrice() {
        val origin=LatLng(-6.598,106.804)
        assertNull(mapGooglePlace(Place.builder().build(),PlaceCategory.Food,origin))
        val fixture=Place.builder().setId("synthetic-test").setDisplayName("Synthetic test venue").setLocation(origin).build()
        val mapped=mapGooglePlace(fixture,PlaceCategory.Food,origin)!!
        assertEquals("google:synthetic-test",mapped.place.id)
        assertNull(mapped.google!!.range); assertNull(mapped.google.rating); assertNull(mapped.google.level)
        assertNull(mapped.google.photo)
    }
    @Test fun requestIncludesPhotoMetadataWithoutReviews() {
        val request=googleSearchRequest(LatLng(-6.598123,106.804456),GooglePlaceCategory.Coffee,2000)
        assertEquals(listOf("cafe","coffee_shop"),request.includedTypes)
        assertEquals(12,request.maxResultCount)
        assertEquals(8,request.placeFields.size)
        assertTrue(request.placeFields.contains(Place.Field.PHOTO_METADATAS))
        assertFalse(request.placeFields.contains(Place.Field.REVIEWS))
    }
    @Test fun resultKeepsOnlyTheFirstPhotoMetadata() {
        val origin = LatLng(-6.598, 106.804)
        val first = PhotoMetadata.builder("places/synthetic-cafe/photos/first").setWidth(700).setHeight(400).build()
        val second = PhotoMetadata.builder("places/synthetic-cafe/photos/second").setWidth(900).setHeight(500).build()
        val fixture = Place.builder().setId("synthetic-cafe").setDisplayName("Test cafe")
            .setLocation(origin).setPhotoMetadatas(listOf(first, second)).build()
        assertEquals(first, mapGooglePlace(fixture, PlaceCategory.Coffee, origin)?.google?.photo)
    }
    @Test fun allCategoriesUseOneRequestAndKeepTheVenueCategory() {
        val origin = LatLng(-6.598, 106.804)
        val request = googleSearchRequest(origin, null, 2000)
        assertEquals(GooglePlaceCategory.entries.flatMap { it.types }.toSet(), request.includedTypes.orEmpty().toSet())
        assertTrue(request.placeFields.contains(Place.Field.TYPES))
        val fixture = Place.builder().setId("synthetic-cafe").setDisplayName("Test cafe")
            .setLocation(origin).setPlaceTypes(listOf("cafe", "establishment")).build()
        assertEquals(PlaceCategory.Coffee, mapGooglePlace(fixture, null, origin)?.place?.category)
    }
    @Test fun keylessBuildDoesNotConstructMapOrClient() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        // This assertion belongs to the keyless variant, not the live Google QA build.
        org.junit.Assume.assumeFalse(BuildConfig.PLACES_ENABLED)
        assertFalse(context.googleMapsReady()); assertNull(newPlacesClient(context))
    }
}
