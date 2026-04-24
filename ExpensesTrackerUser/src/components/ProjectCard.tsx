/**
 * ProjectCard.tsx — Dumb UI component for a single project list item.
 *
 * STITCH → CODE TRANSLATION MAP
 * ─────────────────────────────
 * Card:             bg-surface-lowest (#ffffff), rounded-2xl, p-16 (16pt), gap-12
 *                   1px outline + soft ambient shadow
 * IconCircle:       40×40, color at 6% opacity, icon at 50% size
 * Code badge:       bg-surface-container-low, rounded-full, px-10 py-2,
 *                   10px bold uppercase, color outline (#777587)
 * Project name:     18px semibold, color onSurface (#191c1e), numberOfLines=2
 * FavoriteButton:   44×44 touch target, indigo filled / outline muted
 * Manager/date:     metadata band with surface-container-low background
 * Metric cards:     Budget + Spent, rounded-2xl stat blocks
 * BudgetProgressBar: full width inside card
 * Footer:           usage caption + StatusPill
 *
 * Data contract: EnrichedProject from useProjects.ts
 */
import React, { useMemo } from 'react'
import { View, Pressable } from 'react-native'
import { Text } from 'react-native-paper'
import { MaterialCommunityIcons } from '@expo/vector-icons'
import { colors, projectStatusColors } from '../theme'
import { IconCircle, StatusPill } from './ui'
import { FavoriteButton } from './FavoriteButton'
import { BudgetProgressBar } from './BudgetProgressBar'
import { lightImpact } from '../utils/haptics'

// ─── Status → visual mapping ───────────────────────────────────────────────────

// Keys MUST match UPPER_SNAKE_CASE values stored in Supabase.
// Defensive: normalise all lookups with .toUpperCase() and fall back safely.
const STATUS_ACCENT: Record<string, string> = {
  ACTIVE:    colors.success,
  COMPLETED: colors.outline,
  ON_HOLD:   colors.warning,
}
const STATUS_ACCENT_FALLBACK = colors.outline

const STATUS_ICON: Record<string, string> = {
  ACTIVE:    'briefcase',
  COMPLETED: 'check-circle',
  ON_HOLD:   'pause-circle',
}
const STATUS_ICON_FALLBACK = 'folder'

// Safe neutral fallback — never returns undefined
const STATUS_COLORS_FALLBACK = { bg: '#F1F5F9', text: '#475569' }

function formatUsd(amount: number): string {
  return new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency: 'USD',
    minimumFractionDigits: 2,
  }).format(amount)
}

// ─── Date formatter ────────────────────────────────────────────────────────────

function formatDate(start: number, end: number | null): string {
  const f = (ts: number) =>
    new Date(ts).toLocaleDateString('en-US', {
      month: 'short',
      day: 'numeric',
      year: 'numeric',
    })
  return end ? `${f(start)} → ${f(end)}` : `${f(start)} → Ongoing`
}

// ─── Props ─────────────────────────────────────────────────────────────────────

interface ProjectCardProps {
  project: {
    id: string
    project_code: string
    project_name: string
    project_status: string | null
    project_manager: string
    start_date: number
    end_date: number | null
    project_budget: number
    total_spent_usd: number
    isFavourite: boolean
  }
  onToggleFavourite: (nextState: boolean, projectId: string) => void
  onPress: (projectId: string) => void
}

// ─── Component ─────────────────────────────────────────────────────────────────

export function ProjectCard({ project, onToggleFavourite, onPress }: ProjectCardProps) {
  const key = (project.project_status ?? 'COMPLETED').toUpperCase()
  const accent    = STATUS_ACCENT[key]    ?? STATUS_ACCENT_FALLBACK
  const iconName = STATUS_ICON[key]      ?? STATUS_ICON_FALLBACK
  const sc       = projectStatusColors[key] ?? STATUS_COLORS_FALLBACK
  const spentRatio = project.project_budget > 0
    ? Math.min(Math.round((project.total_spent_usd / project.project_budget) * 100), 100)
    : 0
  const dateRange = useMemo(
    () => formatDate(project.start_date, project.end_date),
    [project.start_date, project.end_date]
  )

  return (
    <Pressable onPress={() => { lightImpact(); onPress(project.id) }}>
      <View
        className="bg-surface-lowest rounded-2xl p-4"
        style={{
          gap: 12,
          borderWidth: 1,
          borderColor: colors.outlineVariant,
          shadowColor: '#191c1e',
          shadowOffset: { width: 0, height: 8 },
          shadowOpacity: 0.04,
          shadowRadius: 18,
          elevation: 2,
        }}
      >
        <View className="flex-row items-center gap-3">
          <IconCircle icon={iconName} color={accent} size={40} />

          <View className="flex-1" style={{ gap: 4 }}>
            <View
              className="self-start rounded-full px-2 py-0.5"
              style={{ backgroundColor: colors.surfaceContainerLow }}
            >
              <Text
                className="text-[10px] font-bold uppercase"
                style={{ color: colors.outline, letterSpacing: 0.8 }}
              >
                {project.project_code}
              </Text>
            </View>

            {/* Project name — 18px semibold, onSurface */}
            <Text
              className="text-[18px] font-semibold leading-snug"
              style={{ color: colors.onSurface }}
              numberOfLines={2}
            >
              {project.project_name}
            </Text>
          </View>

          <FavoriteButton
            projectId={project.id}
            isFavorite={project.isFavourite}
            onToggle={onToggleFavourite}
          />
        </View>

        <View
          className="flex-row items-center gap-1 rounded-2xl px-3 py-2"
          style={{ backgroundColor: colors.surfaceContainerLow }}
        >
          <MaterialCommunityIcons
            name="account-outline"
            size={12}
            color={colors.outline}
          />
          <Text
            className="flex-1"
            style={{ fontSize: 12, color: colors.outline }}
            numberOfLines={1}
          >
            {project.project_manager}
          </Text>
          <MaterialCommunityIcons
            name="calendar-range-outline"
            size={12}
            color={colors.outline}
          />
            <Text style={{ fontSize: 12, color: colors.outline }} numberOfLines={1}>
              {dateRange}
            </Text>
        </View>

        <View className="flex-row gap-2.5">
          <View
            className="flex-1 rounded-2xl px-3.5 py-3"
            style={{ backgroundColor: colors.surfaceContainerLow }}
          >
            <Text style={{ fontSize: 11, color: colors.outline, fontWeight: '700' }}>
              Budget
            </Text>
            <Text
              numberOfLines={1}
              style={{ marginTop: 4, fontSize: 16, fontWeight: '700', color: colors.onSurface }}
            >
              {formatUsd(project.project_budget)}
            </Text>
          </View>

          <View
            className="flex-1 rounded-2xl px-3.5 py-3"
            style={{ backgroundColor: colors.indigo + '12' }}
          >
            <Text style={{ fontSize: 11, color: colors.outline, fontWeight: '700' }}>
              Spent
            </Text>
            <Text
              numberOfLines={1}
              style={{ marginTop: 4, fontSize: 16, fontWeight: '700', color: colors.onSurface }}
            >
              {formatUsd(project.total_spent_usd)}
            </Text>
          </View>
        </View>

        <BudgetProgressBar
          budget={project.project_budget}
          spent={project.total_spent_usd}
        />

        <View className="flex-row items-center justify-between">
          <Text style={{ fontSize: 12, fontWeight: '700', color: colors.outline }}>
            {spentRatio}% budget used
          </Text>

          <StatusPill
            label={project.project_status ?? 'Unknown'}
            textColor={sc.text}
            bgColor={sc.bg}
          />
        </View>
      </View>
    </Pressable>
  )
}
