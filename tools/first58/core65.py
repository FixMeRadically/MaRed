"""Compact native progress cover for a managed Minecraft restart."""

class CorePainter:
 # Default Genesis surfaces and the Servers accent.
 BACKGROUND='#090A0D'
 PANEL='#111216'
 BORDER='#2B2C34'
 TEXT='#D6D4DC'
 MUTED='#A39FAC'
 ACCENT='#FFCC55'

 def __init__(self,minimizable):
  self.last_frame=None
  self.minimizable=minimizable

 def draw(self,canvas,w,h,seconds,message):
  if w<100 or h<100:return
  key=(w,h,message)
  if self.last_frame!=key:
   self.last_frame=key
   canvas.delete('all')
   canvas.configure(bg=self.BACKGROUND)
   width=min(580,w-40)
   left=(w-width)/2
   top=max(18,(h-196)/2)
   canvas.create_rectangle(left,top,left+width,top+196,fill=self.PANEL,outline=self.BORDER)
   canvas.create_rectangle(left+24,top+22,left+27,top+32,fill=self.ACCENT,outline='')
   canvas.create_text(left+36,top+16,text='Обновление MaRed',anchor='nw',
                      font=('TkDefaultFont',15,'bold'),fill=self.TEXT)
   canvas.create_text(left+24,top+70,text=message,anchor='nw',width=int(width-48),
                      font=('TkDefaultFont',11),fill=self.TEXT)
   canvas.create_line(left+24,top+147,left+width-24,top+147,fill=self.BORDER,width=2)
   canvas.create_line(left+24,top+147,left+24,top+147,fill=self.ACCENT,width=2,tags='activity')
   canvas.create_text(left+24,top+167,text='Esc — свернуть' if self.minimizable else 'Esc — остановка',anchor='nw',
                      font=('TkDefaultFont',9),fill=self.MUTED)
  width=min(580,w-40)
  left=(w-width)/2+24
  y=max(18,(h-196)/2)+147
  travel=max(0,width-104)
  phase=(seconds%2)/2
  x=left+travel*(1-abs(2*phase-1))
  canvas.coords('activity',x,y,x+56,y)
