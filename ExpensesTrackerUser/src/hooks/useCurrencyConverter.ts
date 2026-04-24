import { useState, useEffect } from 'react'

export function useCurrencyConverter(amount: number, currency: string) {
  const [convertedAmount, setConvertedAmount] = useState<number | null>(null)
  const [isConverting, setIsConverting] = useState(false)

  useEffect(() => {
    if (currency === 'USD' || amount === 0) {
      setConvertedAmount(amount)
      return
    }

    setIsConverting(true)

    const timer = setTimeout(async () => {
      try {
        const res = await fetch(
          `https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/${currency.toLowerCase()}.json`
        )
        if (!res.ok) throw new Error(`HTTP ${res.status}`)
        const data = await res.json()
        const rate = data[currency.toLowerCase()]?.usd
        if (rate == null) throw new Error('Rate not found in response')
        setConvertedAmount(amount * rate)
      } catch (e) {
        console.warn('[currency-converter] Failed to fetch rate:', e)
        setConvertedAmount(null)
      } finally {
        setIsConverting(false)
      }
    }, 500)

    return () => clearTimeout(timer)
  }, [amount, currency])

  return { convertedAmount, isConverting }
}
