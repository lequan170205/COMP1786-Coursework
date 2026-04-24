package com.expensetracker.admin.data.remote

import com.expensetracker.admin.domain.model.CurrencyResponse
import retrofit2.http.GET
import retrofit2.http.Path

interface CurrencyApi {
    @GET("{baseCurrency}.json")
    suspend fun getExchangeRates(
        @Path("baseCurrency") baseCurrency: String = "usd"
    ): CurrencyResponse
}