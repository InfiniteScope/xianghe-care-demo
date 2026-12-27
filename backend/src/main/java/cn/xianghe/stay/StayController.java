package cn.xianghe.stay;

import cn.xianghe.auth.Actor;
import cn.xianghe.common.Api;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class StayController {
    record Permission(@NotNull Boolean enabled) {}
    record Assignment(@Positive long nurseId) {}
    private final BedService beds;
    private final StayService stays;

    private final InquiryService inquiries;

    public StayController(BedService beds, StayService stays, InquiryService inquiries) {
        this.inquiries = inquiries;
        this.beds = beds;
        this.stays = stays;
    }

    @GetMapping("/beds")
    Api<List<BedMapper.View>> beds(@RequestAttribute Actor actor) { return Api.ok(beds.list(actor)); }

    @GetMapping("/stays")
    Api<List<Stay>> stays(@RequestAttribute Actor actor) { return Api.ok(stays.list(actor)); }

    @PostMapping("/stays")
    Api<Long> admit(@RequestAttribute Actor actor, @Valid @RequestBody StayService.Admission input) {
        return Api.ok(stays.admit(actor, input));
    }

    @PostMapping("/stays/{id}/discharge")
    Api<Void> discharge(@RequestAttribute Actor actor, @PathVariable long id, @Valid @RequestBody Checkout input) {
        stays.discharge(actor, id, input);
        return Api.done();
    }

    @GetMapping("/stays/{id}/differences")
    Api<List<Checkout.Difference>> differences(@RequestAttribute Actor actor, @PathVariable long id) {
        return Api.ok(stays.differences(actor, id));
    }

    @PostMapping("/stays/{id}/inquiry")
    Api<List<InquiryService.Answer>> inquiry(@RequestAttribute Actor actor, @PathVariable long id,
                                             @Valid @RequestBody InquiryService.Inquiry input) {
        return Api.ok(inquiries.inquire(actor, id, input));
    }

    @PostMapping("/stays/{id}/phone")
    Api<Void> phone(@RequestAttribute Actor actor, @PathVariable long id, @Valid @RequestBody InquiryService.Phone input) {
        inquiries.changePhone(actor, id, input);
        return Api.done();
    }

    @PostMapping("/stays/{id}/share")
    Api<Void> share(@RequestAttribute Actor actor, @PathVariable long id, @Valid @RequestBody Permission input) {
        stays.share(actor, id, input.enabled());
        return Api.done();
    }

    @PostMapping("/stays/{id}/assign")
    Api<Void> assign(@RequestAttribute Actor actor, @PathVariable long id, @Valid @RequestBody Assignment input) {
        stays.assign(actor, id, input.nurseId());
        return Api.done();
    }
}
