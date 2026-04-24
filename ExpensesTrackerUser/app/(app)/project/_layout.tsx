import { Stack } from 'expo-router'

// Default: hide all native headers — modal screens use <CustomModalHeader> injected
// into the form screens themselves.
// The project detail screen (index) shows its own via <Stack.Screen options>.
export default function ProjectStackLayout() {
  return (
    <Stack screenOptions={{ headerShown: false }}>
      {/* Project detail list — native header hidden; screen injects <CustomScreenHeader> */}
      <Stack.Screen name="[id]/index" />
      {/* Modals — custom header injected into the screen */}
      <Stack.Screen name="[id]/add-expense" options={{ presentation: 'modal' }} />
      <Stack.Screen name="[id]/edit-expense" options={{ presentation: 'modal' }} />
    </Stack>
  )
}
