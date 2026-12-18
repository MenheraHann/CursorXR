package com.wultonhan.cursorxr

import java.net.URI

/** Only after an explicit local voice command. Never send page text, cookies or links to a model. */
internal fun videoSearch(address: String): Boolean = runCatching {
    val uri=URI(address)
    uri.scheme=="https" && uri.rawAuthority=="search.bilibili.com" &&
        uri.rawPath in setOf("/all","/all/","/video","/video/")
}.getOrDefault(false)

/** Return an ordinal visible video ID, never an arbitrary href or a click on a link. */
internal fun videoResultScript(number:Int):String {
    require(number in 1..10)
    return """(function(){
      if(location.origin!=='https://search.bilibili.com') return null;
      var ids=[], links=document.querySelectorAll('a[href*="/video/"]');
      for(var i=0;i<links.length && i<500;i++){
        var link=links[i];
        if(!link.getClientRects().length)continue;
        try{
          var u=new URL(link.href,location.href);
          if(u.origin!=='https://www.bilibili.com')continue;
          var m=/^\/video\/(BV[0-9A-Za-z]{10})\/?$/.exec(u.pathname);
          if(!m || ids.indexOf(m[1])!==-1)continue;
          ids.push(m[1]);if(ids.length===$number)return m[1];
        }catch(e){}
      }
      return null;
    })()"""
}

internal fun videoResultUrl(raw:String?):String? {
    val id=Regex("\"(BV[0-9A-Za-z]{10})\"").matchEntire(raw.orEmpty())?.groupValues?.get(1) ?: return null
    return "https://www.bilibili.com/video/$id/"
}
