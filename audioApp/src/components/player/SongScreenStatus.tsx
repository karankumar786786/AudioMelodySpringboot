/** Song screen ke loading / "not found" states. */
import { Text, TouchableOpacity, ActivityIndicator } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { Ionicons } from "@expo/vector-icons";
import { songStyles as styles } from "@/styles";

/** Gaana aa raha ho tab poori screen ka spinner. */
export function SongScreenLoading() {
  return (
    <SafeAreaView style={styles.centerContainer}>
      <ActivityIndicator size="large" color="#FFFFFF" />
      <Text style={styles.loadingText}>Loading track...</Text>
    </SafeAreaView>
  );
}

/** Poori screen "Song Not Found" + back button. */
export function SongScreenError({ error, onBack }: { error: unknown; onBack: () => void }) {
  return (
    <SafeAreaView style={styles.centerContainer}>
      <Ionicons name="alert-circle-outline" size={48} color="#FFFFFF" />
      <Text style={styles.errorTitle}>Song Not Found</Text>
      <Text style={styles.errorText}>
        {error instanceof Error ? error.message : "Unable to load song details"}
      </Text>
      <TouchableOpacity style={styles.backButton} onPress={onBack}>
        <Text style={styles.backButtonText}>Go Back</Text>
      </TouchableOpacity>
    </SafeAreaView>
  );
}
