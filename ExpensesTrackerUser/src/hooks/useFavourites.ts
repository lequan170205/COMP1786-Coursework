import { useState, useEffect, useCallback } from 'react'
import { supabase } from '../lib/supabase'
import { useAuth } from '../context/AuthContext'

/**
 * Manages the set of favourited project IDs for the current user.
 * Syncs with the user_favourites junction table in Supabase so favourites
 * persist across devices. Handles optimistic toggle (instant UI update,
 * reverts on failure).
 */
export function useFavourites() {
  const { session } = useAuth()
  const userId = session?.user?.id

  const [favouriteIds, setFavouriteIds] = useState<Set<string>>(new Set())
  const [loading, setLoading]           = useState(true)
  const [error, setError]               = useState<string | null>(null)

  // ── Initial fetch from Supabase ─────────────────────────────────────────────
  useEffect(() => {
    if (!userId) {
      setFavouriteIds(new Set())
      setLoading(false)
      return
    }

    supabase
      .from('user_favourites')
      .select('project_id')
      .eq('user_id', userId)
      .then(({ data, error: sbError }) => {
        if (sbError) {
          setError(sbError.message)
        } else {
          setFavouriteIds(
            new Set((data ?? []).map((r: { project_id: string }) => r.project_id))
          )
        }
        setLoading(false)
      })
  }, [userId])

  // ── Optimistic toggle ────────────────────────────────────────────────────────
  const toggleFavourite = useCallback(
    async (projectId: string) => {
      if (!userId) return

      const isFav = favouriteIds.has(projectId)

      // 1. Optimistic: update state immediately
      setFavouriteIds((prev) => {
        const next = new Set(prev)
        isFav ? next.delete(projectId) : next.add(projectId)
        return next
      })

      // 2. Persist to Supabase
      if (isFav) {
        const { error: sbError } = await supabase
          .from('user_favourites')
          .delete()
          .match({ user_id: userId, project_id: projectId })

        if (sbError) {
          // Revert on failure
          setFavouriteIds((prev) => {
            const next = new Set(prev)
            next.add(projectId)
            return next
          })
          setError(sbError.message)
        }
      } else {
        const { error: sbError } = await supabase
          .from('user_favourites')
          .insert({
            user_id: userId,
            project_id: projectId,
            created_at: Date.now(),
          })

        // Gracefully ignore unique constraint violations (race conditions)
        if (
          sbError &&
          !sbError.message.includes('duplicate') &&
          !sbError.message.includes('unique')
        ) {
          setFavouriteIds((prev) => {
            const next = new Set(prev)
            next.delete(projectId)
            return next
          })
          setError(sbError.message)
        }
      }
    },
    [userId, favouriteIds]
  )

  return { favouriteIds, loading, error, toggleFavourite }
}
