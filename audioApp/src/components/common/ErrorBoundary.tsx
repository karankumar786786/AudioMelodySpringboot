/** App ka error boundary (crash screen + crash report). */
import React, { Component, type ErrorInfo, type ReactNode } from "react";
import { View, Text, TouchableOpacity, StyleSheet } from "react-native";
import { crashReporter } from "@/service/crashReporter";
import { fonts } from "@/theme";

/** Props: andar ke components. */
interface Props {
  children: ReactNode;
  fallback?: ReactNode;
}

/** Error aaya hai ya nahi. */
interface State {
  hasError: boolean;
  error: Error | null;
}

/**
 * Sabse upar ka error boundary: render me aaye bina sambhale errors pakadta hai
 * aur safed screen crash ke bajaye ek achha 'kuch galat hua' screen dikhata hai.
 * Mount hote hi crash reporter ka global JS error handler bhi lagta hai;
 * EXPO_PUBLIC_CRASH_REPORT_URL set na ho to dono kuch nahi karte.
 */
export class ErrorBoundary extends Component<Props, State> {
  constructor(props: Props) {
    super(props);
    this.state = { hasError: false, error: null };
  }

  /** Error aaya - state me daalo taaki fallback dikhe. */
  static getDerivedStateFromError(error: Error): State {
    return { hasError: true, error };
  }

  /** Global JS error handler lagao. */
  componentDidMount() {
    crashReporter.installGlobalHandler();
  }

  /** Error log karo aur crash report bhejo. */
  componentDidCatch(error: Error, errorInfo: ErrorInfo) {
    console.error("[ErrorBoundary] Uncaught render error:", error, errorInfo);
    void crashReporter.report({
      error,
      source: "error-boundary",
      componentStack: errorInfo.componentStack,
    });
  }

  /** "Try again" - error hatao aur dobara render. */
  private handleRetry = () => {
    this.setState({ hasError: false, error: null });
  };

  render() {
    if (this.state.hasError) {
      if (this.props.fallback) {
        return this.props.fallback;
      }

      return (
        <View style={styles.container}>
          <Text style={styles.emoji}>😵</Text>
          <Text style={styles.title}>Something went wrong</Text>
          <Text style={styles.message}>
            The app ran into an unexpected error. Please try again.
          </Text>
          {__DEV__ && this.state.error && (
            <Text style={styles.errorDetail} numberOfLines={6}>
              {this.state.error.message}
            </Text>
          )}
          <TouchableOpacity
            style={styles.retryButton}
            onPress={this.handleRetry}
            activeOpacity={0.8}
            accessibilityRole="button"
            accessibilityLabel="Try again"
          >
            <Text style={styles.retryText}>Try Again</Text>
          </TouchableOpacity>
        </View>
      );
    }

    return this.props.children;
  }
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    justifyContent: "center",
    alignItems: "center",
    backgroundColor: "#0B0A10",
    paddingHorizontal: 32,
  },
  emoji: {
    fontSize: 48,
    fontFamily: fonts.regular,
    marginBottom: 16,
  },
  title: {
    fontSize: 22,
    fontFamily: fonts.bold,
    color: "#FFFFFF",
    marginBottom: 8,
  },
  message: {
    fontSize: 15,
    fontFamily: fonts.regular,
    color: "#999999",
    textAlign: "center",
    lineHeight: 22,
    marginBottom: 16,
  },
  errorDetail: {
    fontSize: 12,
    color: "#FF6B6B",
    textAlign: "center",
    fontFamily: "monospace",
    marginBottom: 24,
    paddingHorizontal: 16,
  },
  retryButton: {
    backgroundColor: "#FFFFFF",
    paddingHorizontal: 32,
    paddingVertical: 14,
    borderRadius: 30,
  },
  retryText: {
    fontSize: 16,
    fontFamily: fonts.semibold,
    color: "#0B0A10",
  },
});
