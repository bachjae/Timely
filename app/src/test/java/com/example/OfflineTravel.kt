package com.example

import com.example.data.repository.TravelServices

/** No router, place search or GPS, so a test gives the same answer with and without internet. */
internal fun offlineTravel() = TravelServices(route = { _, _, _, _ -> null }, geocode = { null }, position = { null })
