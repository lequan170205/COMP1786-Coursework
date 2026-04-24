/**
 * ProjectListScreen — smart container.
 *
 * Responsibilities:
 *   - Fetch data via useProjects + useFavourites
 *   - Maintain filter / search / sort state
 *   - Pass fully-derived props to dumb components
 *   - Render all 4 UI states
 *
 * STITCH → CODE TRANSLATION MAP (Indigo Ledger "Financial Atelier")
 * ─────────────────────────────────────────────────────────────────
 * Hero:          LinearGradient #3525cd → #4f46e5, paddingTop insets.top+16, pb-20, px-16
 * Title:         "My Projects", 24px 700 white
 * Subtitle:      project count, 14px white-75
 * Favorites btn: heart (white), 44×44, toggles favourites-only filter
 * Hero stats:     3 translucent metric cards for budget / spent / projects
 * Search bar:    bg-white, rounded-2xl, h-11, magnify icon outline
 * Filter chips:  active=white+indigo text | inactive=white/20+white/80 text
 * Background:    #f7f9fb (colors.background)
 * Loading:       SkeletonList (3 shimmer cards) — NOT ActivityIndicator
 * Error:        bg ilErrorContainer (#ffdad6), alert-circle + text + retry
 * Empty:        EmptyState from ui.tsx (already updated)
 * Footer:       bg-background, sign out button, color outline
 *
 * Data flow:
 *   useFavourites → favouriteIds → useProjects → EnrichedProject[]
 *                                                         ↓
 *                              FlatList → <ProjectCard />  ← dumb UI
 *                              SkeletonList                 ← loading
 *                              EmptyState                  ← empty
 *                              ErrorBanner                 ← error
 */
import { useState, useEffect, useMemo, useCallback } from 'react'
import {
  View,
  FlatList,
  RefreshControl,
  Pressable,
  TextInput,
  Platform,
} from 'react-native'
import { SafeAreaView, useSafeAreaInsets } from 'react-native-safe-area-context'
import { Text, Button, Surface } from 'react-native-paper'
import { MaterialCommunityIcons } from '@expo/vector-icons'
import { LinearGradient } from 'expo-linear-gradient'
import { Stack, useRouter, useFocusEffect } from 'expo-router'
import { useAuth } from '../../src/context/AuthContext'
import { useProjects, type EnrichedProject } from '../../src/hooks/useProjects'
import { useFavourites } from '../../src/hooks/useFavourites'
import { EmptyState } from '../../src/components/ui'
import { DatePickerModal } from '../../src/components/DatePickerModal'
import { ProjectCard } from '../../src/components/ProjectCard'
import { SkeletonList } from '../../src/components/SkeletonCard'
import { colors } from '../../src/theme'
import { lightImpact, mediumImpact } from '../../src/utils/haptics'

// ─── Design tokens ──────────────────────────────────────────────────────────────
const ACCENT    = colors.indigo          // #3525cd — deep indigo
const ACCENT_LT = colors.indigoContainer // #4f46e5 — indigo-600
const DEBOUNCE_MS = 400

// ─── Helpers ───────────────────────────────────────────────────────────────────

function formatCompactDate(ts: number): string {
  const d = new Date(ts)
  return (
    `${String(d.getDate()).padStart(2, '0')}/` +
    `${String(d.getMonth() + 1).padStart(2, '0')}/` +
    `${String(d.getFullYear()).slice(-2)}`
  )
}

function formatCompactUsd(amount: number): string {
  return new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency: 'USD',
    notation: 'compact',
    maximumFractionDigits: amount >= 100000 ? 1 : 2,
  }).format(amount)
}

// ─── Error Banner ───────────────────────────────────────────────────────────────

/**
 * Indigo Ledger error banner:
 * bg ilErrorContainer (#ffdad6), rounded-xl, mx-4 mt-3 p-3.5
 */
function ErrorBanner({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <Surface
      className="mx-4 mt-3 p-3.5 rounded-xl"
      elevation={0}
      style={{ backgroundColor: colors.ilErrorContainer }}
    >
      <View className="flex-row items-center gap-2">
        <MaterialCommunityIcons name="alert-circle" size={18} color={colors.ilError} />
        <Text className="flex-1" style={{ fontSize: 14, color: colors.ilError }}>
          {message}
        </Text>
        <Button
          mode="text"
          compact
          onPress={onRetry}
          textColor={colors.ilError}
        >
          Retry
        </Button>
      </View>
    </Surface>
  )
}

function HeroMetricCard({
  label,
  value,
}: {
  label: string
  value: string
}) {
  return (
    <View
      className="flex-1 rounded-2xl px-3.5 py-3.5"
      style={{
        backgroundColor: 'rgba(255,255,255,0.14)',
        borderWidth: 1,
        borderColor: 'rgba(255,255,255,0.16)',
      }}
    >
      <Text
        style={{
          fontSize: 11,
          fontWeight: '600',
          letterSpacing: 0.5,
          color: 'rgba(255,255,255,0.7)',
        }}
      >
        {label}
      </Text>
      <Text
        numberOfLines={1}
        style={{
          marginTop: 6,
          fontSize: 17,
          fontWeight: '700',
          color: '#FFFFFF',
        }}
      >
        {value}
      </Text>
    </View>
  )
}

// ─── Date Filter Pill ───────────────────────────────────────────────────────────

function DateFilterPill({
  dateFilter,
  onPress,
  onClear,
}: {
  dateFilter: number | null
  onPress: () => void
  onClear: () => void
}) {
  const has = Boolean(dateFilter)
  return (
    <Pressable
      onPress={has ? undefined : onPress}
      className={
        has
          ? 'flex-row items-center gap-1 px-2.5 py-1.5 rounded-full bg-white/25 border border-white/40 shrink-0'
          : 'flex-row items-center gap-1 px-2.5 py-1.5 rounded-full bg-white/18 border border-white/25 shrink-0'
      }
    >
      <MaterialCommunityIcons
        name="calendar"
        size={14}
        color={has ? '#fff' : 'rgba(255,255,255,0.75)'}
      />
      {has ? (
        <>
          <Text style={{ fontSize: 12, fontWeight: '600', color: '#FFFFFF' }}>
            {formatCompactDate(dateFilter!)}
          </Text>
          <Pressable onPress={(e) => { e.stopPropagation(); onClear() }} hitSlop={12}>
            <MaterialCommunityIcons name="close" size={12} color="#fff" />
          </Pressable>
        </>
      ) : (
        <Text style={{ fontSize: 12, fontWeight: '600', color: 'rgba(255,255,255,0.82)' }}>
          Date
        </Text>
      )}
    </Pressable>
  )
}

// ─── Filter Chip ───────────────────────────────────────────────────────────────

/**
 * Filter chip — Indigo Ledger spec:
 *   Active:   bg-white, text indigo (#3525cd)
 *   Inactive: bg-white/20, text white/80
 */
function FilterChip({
  label,
  active,
  onPress,
  icon,
}: {
  label: string
  active: boolean
  onPress: () => void
  icon?: string
}) {
  return (
    <Pressable
      onPress={onPress}
      className={
        active
          ? 'flex-row items-center gap-1 px-3.5 py-1.5 rounded-full bg-white border border-white'
          : 'flex-row items-center gap-1 px-3.5 py-1.5 rounded-full bg-white/20 border border-white/25'
      }
    >
      {icon && (
        <MaterialCommunityIcons
          name={icon as any}
          size={13}
          color={active ? ACCENT : 'rgba(255,255,255,0.8)'}
        />
      )}
      <Text
        style={{
          fontSize: 13,
          fontWeight: '600',
          color: active ? ACCENT : '#FFFFFF',
        }}
      >
        {label}
      </Text>
    </Pressable>
  )
}

// ─── Item Separator ─────────────────────────────────────────────────────────────

function ItemSeparator() {
  return <View style={{ height: 10 }} />
}

// ─── Favorites-only heart toggle (hero) ────────────────────────────────────────

/**
 * Heart icon button in hero — toggles favourites-only filter.
 * Indigo Ledger: white heart filled/hollow.
 */
function FavoritesToggle({
  active,
  onToggle,
}: {
  active: boolean
  onToggle: () => void
}) {
  return (
    <Pressable
      onPress={onToggle}
      hitSlop={12}
      className="w-11 h-11 items-center justify-center rounded-full"
      accessibilityRole="button"
      accessibilityLabel="Toggle favourites filter"
      accessibilityState={{ selected: active }}
    >
      <MaterialCommunityIcons
        name={active ? 'heart' : 'heart-outline'}
        size={22}
        color="#fff"
      />
    </Pressable>
  )
}

// ─── Screen ─────────────────────────────────────────────────────────────────────

export default function ProjectListScreen() {
  const { signOut } = useAuth()
  const { favouriteIds, toggleFavourite } = useFavourites()
  const router = useRouter()
  const insets = useSafeAreaInsets()

  // ── Filter state ───────────────────────────────────────────────────────────
  const [searchQuery, setSearchQuery]         = useState('')
  const [debouncedQuery, setDebouncedQuery]    = useState('')
  const [dateFilter, setDateFilter]           = useState<number | null>(null)
  const [showDatePicker, setShowDatePicker]    = useState(false)
  const [favouritesOnly, setFavouritesOnly]   = useState(false)

  // ── Debounce search ───────────────────────────────────────────────────────
  useEffect(() => {
    const t = setTimeout(() => setDebouncedQuery(searchQuery), DEBOUNCE_MS)
    return () => clearTimeout(t)
  }, [searchQuery])

  // ── Data ─────────────────────────────────────────────────────────────────
  const { projects, loading, isFetching, error, refetch } = useProjects(
    debouncedQuery,
    dateFilter,
    favouriteIds
  )

  // ── Refetch on focus — stale-while-revalidate pattern.
  // Triggers whenever the screen becomes visible (e.g. back navigation from detail).
  // The stale data stays on-screen while the new fetch runs.
  useFocusEffect(
    useCallback(() => {
      refetch()
    }, [refetch])
  )

  // ── Sort: favourites first, then by start_date desc ───────────────────────
  const displayedProjects = useMemo<EnrichedProject[]>(() => {
    const sorted = [...projects].sort((a, b) => {
      if (a.isFavourite !== b.isFavourite) return a.isFavourite ? -1 : 1
      return b.start_date - a.start_date
    })
    return favouritesOnly ? sorted.filter((p) => p.isFavourite) : sorted
  }, [projects, favouritesOnly])

  const heroStats = useMemo(() => {
    const totalBudget = displayedProjects.reduce((sum, project) => sum + (project.project_budget ?? 0), 0)
    const totalSpent = displayedProjects.reduce((sum, project) => sum + (project.total_spent_usd ?? 0), 0)
    return {
      totalBudget,
      totalSpent,
      projectCount: displayedProjects.length,
    }
  }, [displayedProjects])

  const subtitle = loading
    ? 'Loading…'
    : `${displayedProjects.length} project${displayedProjects.length !== 1 ? 's' : ''}`

  // ── Handlers ─────────────────────────────────────────────────────────────
  const handleDateConfirm = (ts: number) => {
    setDateFilter(ts)
    setShowDatePicker(false)
  }
  const handleDateCancel  = () => setShowDatePicker(false)
  const clearDateFilter = () => {
    lightImpact()
    setDateFilter(null)
  }
  const handleSignOut = () => {
    mediumImpact()
    signOut()
  }

  const renderItem = ({ item }: { item: EnrichedProject }) => (
    <ProjectCard
      project={item}
      onToggleFavourite={(_nextState, id) => toggleFavourite(id)}
      onPress={(id) => {
        lightImpact()
        router.push(`/(app)/project/${id}`)
      }}
    />
  )

  const renderEmpty = () => {
    if (loading) return null
    if (error)   return null
    return (
      <EmptyState
        icon="folder-open-outline"
        title="No projects yet"
        subtitle="Your projects will appear here once created."
        isFiltered={false}
      />
    )
  }

  const heroPaddingTop = Platform.OS === 'ios' ? 0 : 16

  return (
    <>
      <Stack.Screen options={{ headerShown: false }} />

      <View className="flex-1">
        {/* ── Hero Header — Indigo Ledger LinearGradient ────────────────────── */}
        <LinearGradient
          colors={[ACCENT, ACCENT_LT]}
          start={{ x: 0, y: 0 }}
          end={{ x: 1, y: 1 }}
          style={{ paddingTop: heroPaddingTop }}
        >
          <SafeAreaView edges={['top']} className="px-4 pb-5">

            {/* Title row */}
            <View className="flex-row items-start justify-between mb-4 pt-2">
              <View>
                {/* Hero title — 24px 700 white */}
                <Text
                  style={{
                    fontSize: 24,
                    fontWeight: '700',
                    letterSpacing: -0.3,
                    color: '#FFFFFF',
                  }}
                >
                  My Projects
                </Text>
                {/* Subtitle — 14px white/75 */}
                <Text
                  style={{
                    marginTop: 2,
                    fontSize: 14,
                    fontWeight: '500',
                    color: 'rgba(255,255,255,0.75)',
                  }}
                >
                  {subtitle}
                </Text>
              </View>

              {/* Favorites-only toggle */}
              <FavoritesToggle
                active={favouritesOnly}
                onToggle={() => { lightImpact(); setFavouritesOnly((v) => !v) }}
              />
            </View>

            <View className="flex-row gap-2.5 mb-4">
              <HeroMetricCard label="Budget" value={formatCompactUsd(heroStats.totalBudget)} />
              <HeroMetricCard label="Spent" value={formatCompactUsd(heroStats.totalSpent)} />
              <HeroMetricCard label="Projects" value={String(heroStats.projectCount)} />
            </View>

            {/* Search bar — white bg, rounded-2xl, h-11 */}
            <View className="flex-row items-center bg-surface-lowest rounded-2xl px-3 h-11 mb-3">
              <MaterialCommunityIcons
                name="magnify"
                size={20}
                color={colors.outline}
                style={{ marginRight: 10 }}
              />
              <TextInput
                className="flex-1 py-0"
                style={{ fontSize: 16, color: colors.onSurface }}
                placeholder="Search by code or name…"
                placeholderTextColor={colors.outline}
                value={searchQuery}
                onChangeText={setSearchQuery}
              />
              {searchQuery.length > 0 && (
                <Pressable onPress={() => setSearchQuery('')} hitSlop={12}>
                  <MaterialCommunityIcons
                    name="close-circle"
                    size={18}
                    color={colors.outline}
                  />
                </Pressable>
              )}
            </View>

            {/* Filter chips + date pill */}
            <View className="flex-row items-center gap-2">
              <FilterChip
                label="All"
                active={!favouritesOnly}
                onPress={() => { lightImpact(); setFavouritesOnly(false) }}
              />
              <FilterChip
                label="Favourites"
                active={favouritesOnly}
                onPress={() => { lightImpact(); setFavouritesOnly(true) }}
                icon="heart"
              />
              <View className="flex-1" />
              <DateFilterPill
                dateFilter={dateFilter}
                onPress={() => setShowDatePicker(true)}
                onClear={clearDateFilter}
              />
            </View>
          </SafeAreaView>
        </LinearGradient>

        {/* ── Content ──────────────────────────────────────────────────────── */}
        {/* Error banner above list */}
        {error && <ErrorBanner message={error} onRetry={refetch} />}

        {/* Loading: Skeleton shimmer — NOT ActivityIndicator */}
        {loading && projects.length === 0 ? (
          <View className="flex-1 pt-5">
            <SkeletonList count={3} />
          </View>
        ) : (
          <FlatList
            data={displayedProjects}
            keyExtractor={(item) => item.id}
            renderItem={renderItem}
            ListEmptyComponent={renderEmpty}
            ItemSeparatorComponent={ItemSeparator}
            refreshControl={
              <RefreshControl
                refreshing={isFetching}
                onRefresh={refetch}
                colors={[ACCENT]}
                tintColor={ACCENT}
              />
            }
            contentContainerStyle={
              displayedProjects.length === 0
                ? {
                    flexGrow: 1,
                    paddingHorizontal: 16,
                    paddingTop: 20,
                    paddingBottom: insets.bottom + 16,
                  }
                : {
                    paddingHorizontal: 16,
                    paddingTop: 20,
                    paddingBottom: insets.bottom + 16,
                  }
            }
          />
        )}

        {/* ── Footer — sign out ───────────────────────────────────────────── */}
        <SafeAreaView
          edges={['bottom']}
          className="items-center py-2"
          style={{ backgroundColor: colors.background }}
        >
          <Button
            mode="text"
            onPress={handleSignOut}
            icon="logout"
            textColor={colors.outline}
            compact
          >
            Sign out
          </Button>
        </SafeAreaView>
      </View>

      {/* Date Picker Modal */}
      <DatePickerModal
        visible={showDatePicker}
        value={dateFilter}
        onConfirm={handleDateConfirm}
        onCancel={handleDateCancel}
        subtitle="Show projects active on this date"
      />
    </>
  )
}
