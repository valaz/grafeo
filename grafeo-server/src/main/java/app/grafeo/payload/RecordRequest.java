package app.grafeo.payload;

import lombok.Data;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

@Data
public class RecordRequest {

    @NotNull
    private Long indicatorId;

    @NotNull
    private Double value;

    @NotNull
    private LocalDate date;
}
