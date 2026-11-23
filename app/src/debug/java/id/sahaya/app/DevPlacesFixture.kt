package id.sahaya.app
internal val demoRecords = listOf(
    PlaceExtra(BogorPlace("demo:warung", "Contoh · Warung Singgah", PlaceCategory.Food, -6.598, 106.804, null),
        PlacePrice(12000, 20000), "Contoh ulasan: Ada tempat duduk untuk istirahat.", true, sample = true),
    PlaceExtra(BogorPlace("demo:kedai", "Contoh · Kedai Rehat", PlaceCategory.Food, -6.61, 106.824, null),
        PlacePrice(8000, 15000), "Contoh ulasan: Makanan tersedia untuk dibawa pulang.", true, sample = true),
    PlaceExtra(BogorPlace("demo:toko", "Contoh · Toko Persinggahan", PlaceCategory.Shop, -6.596, 106.808, null),
        PlacePrice(5000, 18000), "Contoh ulasan: Ada minuman dan camilan.", true, sample = true),
    PlaceExtra(BogorPlace("demo:toilet", "Contoh · Toilet Singgah", PlaceCategory.Toilet, -6.599, 106.805, null),
        PlacePrice(2000, 2000), "Contoh ulasan: Toilet mudah ditemukan.", true, sample = true),
)
internal val demoPlaces = demoRecords.map { it.place }
