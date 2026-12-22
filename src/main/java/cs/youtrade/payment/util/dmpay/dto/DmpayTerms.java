package cs.youtrade.payment.util.dmpay.dto;

import com.google.gson.annotations.SerializedName;
import java.math.BigDecimal;

public record DmpayTerms(boolean available, BigDecimal rate,
                         @SerializedName("min_rub") BigDecimal minimum,
                         @SerializedName("max_rub") BigDecimal maximum) {
}
