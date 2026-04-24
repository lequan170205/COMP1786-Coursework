import { View } from 'react-native'
import { Chip, Text } from 'react-native-paper'
import { lightImpact } from '../utils/haptics'

interface ChipSelectorProps<T extends string> {
  label: string
  options: readonly T[]
  value: T | null
  onChange: (value: T) => void
  error?: boolean
}

export function ChipSelector<T extends string>({
  label,
  options,
  value,
  onChange,
  error,
}: ChipSelectorProps<T>) {
  const handlePress = (opt: T) => {
    lightImpact()
    onChange(opt)
  }

  return (
    <View className="mb-3">
      <Text
        variant="labelMedium"
        className={error ? 'text-xs font-medium text-error mb-2' : 'text-xs font-medium text-text-secondary mb-2'}
      >
        {label}
      </Text>
      <View className="flex-row flex-wrap gap-2">
        {options.map((opt) => {
          const selected = value === opt
          return (
            <Chip
              key={opt}
              selected={selected}
              onPress={() => handlePress(opt)}
              className={selected ? 'bg-primary' : 'bg-surface-variant'}
              textStyle={selected ? { color: '#fff', fontWeight: '600' } : { color: '#64748B' }}
              mode={selected ? 'flat' : 'outlined'}
            >
              {opt}
            </Chip>
          )
        })}
      </View>
    </View>
  )
}
