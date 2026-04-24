package com.expensetracker.admin.domain.model

import com.google.gson.annotations.SerializedName

data class CurrencyResponse(
    val date: String,
    @SerializedName("usd")
    val rates: Map<String, Double> 
)