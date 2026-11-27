package io.captain.tools.model;

import android.os.Parcel;
import android.os.Parcelable;
import androidx.annotation.NonNull;

public class KeywordModel implements Parcelable {
    public String keyword;
    public int level; // 0: Low, 1: Normal, 2: Medium, 3: High, 4: Critical

    public KeywordModel(String keyword, int level) {
        this.keyword = keyword;
        this.level = level;
    }

    protected KeywordModel(Parcel in) {
        keyword = in.readString();
        level = in.readInt();
    }

    public static final Creator<KeywordModel> CREATOR = new Creator<KeywordModel>() {
        @Override
        public KeywordModel createFromParcel(Parcel in) {
            return new KeywordModel(in);
        }

        @Override
        public KeywordModel[] newArray(int size) {
            return new KeywordModel[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeString(keyword);
        dest.writeInt(level);
    }
    
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        KeywordModel that = (KeywordModel) o;
        return keyword != null ? keyword.equals(that.keyword) : that.keyword == null;
    }

    @Override
    public int hashCode() {
        return keyword != null ? keyword.hashCode() : 0;
    }

    public String getLevelName() {
        switch (level) {
            case 4: return "CRITICAL";
            case 3: return "HIGH";
            case 2: return "MEDIUM";
            case 1: return "NORMAL";
            default: return "LOW";
        }
    }
    
    public int getLevelColor() {
        switch (level) {
            case 4: return 0xFFEF5350; // Red
            case 3: return 0xFFFF9800; // Orange
            case 2: return 0xFFFFEB3B; // Yellow
            case 1: return 0xFF4CAF50; // Green
            default: return 0xFFBDBDBD; // Gray
        }
    }
}
