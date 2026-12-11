package cs.youtrade.payment.util.trybit.dto;

import com.google.gson.annotations.SerializedName;

public record TrybitApiResponse<T>(String status, T result, @SerializedName("all_count") Integer allCount) {
}
