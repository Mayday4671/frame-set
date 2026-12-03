<script setup lang="ts">
import betweenTheShelves from '~/assets/images/admin-login/between-the-shelves.jpg'
import windowReading from '~/assets/images/admin-login/window-reading.jpg'
import woodenTable from '~/assets/images/admin-login/wooden-table.jpg'
import choosingABook from '~/assets/images/admin-login/choosing-a-book.jpg'
import windowProfile from '~/assets/images/admin-login/window-profile.jpg'
import bookshelfPortrait from '~/assets/images/admin-login/bookshelf-portrait.jpg'

const artwork = [betweenTheShelves, windowReading, woodenTable, choosingABook, windowProfile, bookshelfPortrait]
</script>

<template>
  <div class="admin-login-artwork" aria-hidden="true">
    <InspiraLens :zoom-factor="1.16" :lens-size="188" :rest-position="{ x: 38, y: 49 }">
      <div class="admin-login-tiles">
        <img v-for="photo in artwork" :key="photo" :src="photo" alt="" width="510" height="510" decoding="async" />
      </div>
    </InspiraLens>
  </div>
</template>
