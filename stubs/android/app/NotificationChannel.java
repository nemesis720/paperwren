package android.app;
/** Compile-time only: the SDK in Ubuntu's archive predates this class. Never packaged. */
public final class NotificationChannel implements android.os.Parcelable {
    public NotificationChannel(String id, CharSequence name, int importance) {}
    public void setShowBadge(boolean b) {}
    public int describeContents() { return 0; }
    public void writeToParcel(android.os.Parcel p, int f) {}
}
