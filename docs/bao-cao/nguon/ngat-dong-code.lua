-- Cho phép xuống dòng trong code inline (ô bảng hẹp): sau | : / , _ = ;
-- Chỉ áp dụng khi xuất LaTeX/PDF.
local function esc(s)
  s = s:gsub("[\\{}$&#^_%%~]", function(c)
    if c == "\\" then return "\\textbackslash{}"
    elseif c == "^" then return "\\textasciicircum{}"
    elseif c == "~" then return "\\textasciitilde{}"
    else return "\\" .. c end
  end)
  return s
end

function Code(el)
  if not FORMAT:match("latex") then return nil end
  local out = {}
  for _, ch in utf8.codes(el.text) do
    local c = utf8.char(ch)
    local e = esc(c)
    out[#out + 1] = e
    if c:match("[|:/,_=;]") then out[#out + 1] = "\\allowbreak{}" end
  end
  return pandoc.RawInline("latex", "\\texttt{" .. table.concat(out) .. "}")
end
