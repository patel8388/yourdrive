package com.shreeji.yourdrive.ai

/** Public LiteRT-LM distribution pointers, pinned to revision + SHA-256. */
enum class LocalModel(
    val label:String,val sizeLabel:String,val description:String,val url:String,val sha256:String,
    val expectedBytes:Long,val minFreeBytes:Long,val tokens:Int,val maxPromptChars:Int
){
    TINY("SmolLM2 135M","143 MB","Smallest · simple English text tasks",
        "https://huggingface.co/litert-community/SmolLM2-135M-Instruct/resolve/749fc23bc8d7ef89db031d075004289c88f41c2f/SmolLM2_135M_Instruct.litertlm",
        "ccdc5c85735743f081b7d44ca309cab569f76c0f2f0e8e163449a63721969c37",142819328,300_000_000,2048,3000),
    LITE("Qwen2 0.5B","647 MB","Lightweight · basic questions and drafts",
        "https://huggingface.co/litert-community/Qwen2-0.5B-Instruct/resolve/0e209e163e1bc302c19d0fb67101e6ca2cdd1fcb/Qwen2_0.5B_Instruct.litertlm",
        "0f01cc004b8eb62b92ba6be85ed05a248ba0d2f78af94c4949b313eccfb4c157",647377840,900_000_000,2048,3000),
    GEMMA4("Gemma 4 E2B","2.58 GB","Higher capability · more memory required",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/95d108359598714b42933b5efff29987823e688b/gemma-4-E2B-it.litertlm",
        "ab7838cdfc8f77e54d8ca45eadceb20452d9f01e4bfade03e5dce27911b27e42",0,3_000_000_000,4096,12000);
    val title get()="$label · $sizeLabel"
}
