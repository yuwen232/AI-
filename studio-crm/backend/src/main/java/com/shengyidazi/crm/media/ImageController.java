package com.shengyidazi.crm.media;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/v1/media/images")
public class ImageController {
    private final ImageAnalysisService images;
    public ImageController(ImageAnalysisService images){this.images=images;}
    @PostMapping(value="/analyze",consumes="multipart/form-data")
    public JsonNode analyze(@RequestParam("file") MultipartFile file){return images.analyze(file);}
}
